package org.tsicoop.compass.framework;

import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.json.simple.JSONObject;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;


public class InterceptingFilter implements Filter {

    private static final String URL_DELIMITER = "/";
    private static final String ADMIN_URI_PATH = "admin";
    private static final String CLIENT_URI_PATH = "client";

    private static final String BOOTSTRAP_URI_PATH = "bootstrap";
    private static final String API_PREFIX = "/api/v1/"; // Assuming API paths are /api/v1/user, /api/v1/policy etc.

    // Whitelist of _func values allowed for client API calls
    private static final Set<String> CLIENT_ALLOWED_FUNCS = new HashSet<>(Arrays.asList(
            "record_consent",
            "get_active_consent", // Renamed from getPrincipal to match ConsentRecordService
            "get_policy", // For specific policy version retrieval
            "get_active_policy", // For active policy retrieval
            "link_user",
            "submit_grievance", // Allowing grievance submission from client
            "get_grievance",
            "validate_consent",
            "list_consent_history",
            "list_user_grievances",
            "get_consent_record_details",
            "withdraw_consent",
            "erasure_request",
            "list_purge_requests",
            "update_purge_status",
            "list_notifications",
            "mark_notification_read",
            "record_parent_consent"
            // Add other client-facing functions as needed
    ));

    private static final Set<String> ADMIN_NOAUTH_FUNCS = new HashSet<>(Arrays.asList(
            "reset_password",
            "login",
            "logout",
            "verify_recovery_key",
            "reset_password_via_recovery"
    ));

    // Maps admin service names to their GRC module name in role_permissions
    private static final Map<String, String> SERVICE_MODULE_MAP = new HashMap<>();
    static {
        SERVICE_MODULE_MAP.put("platform",    "platform");
        SERVICE_MODULE_MAP.put("governance",  "governance");
        SERVICE_MODULE_MAP.put("risk",        "risks");
        SERVICE_MODULE_MAP.put("controls",    "controls");
        SERVICE_MODULE_MAP.put("audit",       "evidence");
        SERVICE_MODULE_MAP.put("ops",         "operations");
        SERVICE_MODULE_MAP.put("incidents",   "incidents");
        SERVICE_MODULE_MAP.put("reports",     "reports");
        SERVICE_MODULE_MAP.put("apikey",      "platform");
        SERVICE_MODULE_MAP.put("selfservice", "selfservice");
        SERVICE_MODULE_MAP.put("supervisor",  "selfservice");
        // Software/Crypto Inventory moved under IT Operations; permission now follows 'operations'.
        SERVICE_MODULE_MAP.put("supplychain", "operations");
        SERVICE_MODULE_MAP.put("data",        "data");
        SERVICE_MODULE_MAP.put("dataflows",   "data");
        SERVICE_MODULE_MAP.put("dpia",        "data");
        SERVICE_MODULE_MAP.put("discovery",   "data");
        SERVICE_MODULE_MAP.put("tprm",        "risks");
        SERVICE_MODULE_MAP.put("vendorportal", "vendorportal");
        SERVICE_MODULE_MAP.put("messagegroups", "messagegroups");
    }

    // Within the "ops" service, ticket actions are gated by the "helpdesk"
    // module instead of "operations" - so a role can be scoped to tickets
    // only (any role created via Roles & Permissions defaults to exactly
    // this - see db/27_dynamic_roles.sql) without also granting access to
    // Change Management/Asset Inventory/Vendor Register/Software & Crypto
    // Inventory, which share "operations". Safe for every role that predates
    // this split (ADMIN, GRC_OFFICER, IT_STAFF, SUPERVISOR): role_permissions
    // has always seeded 'helpdesk' at the same level as 'operations' for
    // those four, so their effective access is unchanged.
    private static final Set<String> OPS_HELPDESK_FUNCS = new HashSet<>(Arrays.asList(
        "list_tickets", "add_ticket", "update_ticket", "delete_ticket", "escalate_ticket",
        "list_ticket_attachments", "get_ticket_attachment", "list_ticket_categories",
        "list_ticket_subcategories", "import_tickets", "list_staff"
    ));

    // role:module -> permission_level, with expiry timestamp (5-minute TTL)
    private static final Map<String, String[]> PERM_CACHE = new ConcurrentHashMap<>();
    private static final long PERM_CACHE_TTL_MS = 300_000L;

    static String getPermissionLevel(String role, String module) {
        String key = role + ":" + module;
        String[] cached = PERM_CACHE.get(key);
        if (cached != null && System.currentTimeMillis() < Long.parseLong(cached[1])) {
            return cached[0];
        }
        String level = "NONE";
        PoolDB pool = null;
        Connection conn = null;
        PreparedStatement pstmt = null;
        ResultSet rs = null;
        try {
            pool = new PoolDB();
            conn = pool.getConnection();
            pstmt = conn.prepareStatement(
                "SELECT permission_level FROM role_permissions WHERE role = ? AND module = ?"
            );
            pstmt.setString(1, role);
            pstmt.setString(2, module);
            rs = pstmt.executeQuery();
            if (rs.next()) level = rs.getString("permission_level");
            PERM_CACHE.put(key, new String[]{level, String.valueOf(System.currentTimeMillis() + PERM_CACHE_TTL_MS)});
        } catch (Exception e) {
            System.err.println("[RBAC] Permission lookup failed for role=" + role + " module=" + module + ": " + e.getMessage());
        } finally {
            if (pool != null) pool.cleanup(rs, pstmt, conn);
        }
        return level;
    }

    // _func prefixes that never modify data; everything else needs WRITE or higher on the module.
    private static final String[] READ_ONLY_FUNC_PREFIXES = {"get_", "list_", "search_", "export_", "download_", "count_", "check_"};

    private static boolean isReadOnlyFunc(String func) {
        if (func == null) return false;
        String f = func.toLowerCase();
        for (String prefix : READ_ONLY_FUNC_PREFIXES) {
            if (f.startsWith(prefix)) return true;
        }
        return false;
    }

    // Permission Scopes
    private static final String SCOPE_READ = "READ";
    private static final String SCOPE_WRITE = "WRITE";
    private static final String SCOPE_PURGE = "PURGE";

    // Mapping of functions to Permission Scopes as per rbac_mapping.md
    private static final Map<String, String> CLIENT_FUNC_SCOPES = new HashMap<>();

    static {
        // --- WRITE SCOPE ---
        CLIENT_FUNC_SCOPES.put("record_consent", SCOPE_WRITE);
        CLIENT_FUNC_SCOPES.put("record_parent_consent", SCOPE_WRITE);
        CLIENT_FUNC_SCOPES.put("link_user", SCOPE_WRITE);
        CLIENT_FUNC_SCOPES.put("withdraw_consent", SCOPE_WRITE);
        CLIENT_FUNC_SCOPES.put("submit_grievance", SCOPE_WRITE);
        CLIENT_FUNC_SCOPES.put("mark_notification_read", SCOPE_WRITE);
        CLIENT_FUNC_SCOPES.put("erasure_request", SCOPE_WRITE);

        // --- READ SCOPE ---
        CLIENT_FUNC_SCOPES.put("get_active_consent", SCOPE_READ);
        CLIENT_FUNC_SCOPES.put("list_consent_history", SCOPE_READ);
        CLIENT_FUNC_SCOPES.put("get_consent_record_details", SCOPE_READ);
        CLIENT_FUNC_SCOPES.put("validate_consent", SCOPE_READ);
        CLIENT_FUNC_SCOPES.put("get_grievance", SCOPE_READ);
        CLIENT_FUNC_SCOPES.put("list_user_grievances", SCOPE_READ);
        CLIENT_FUNC_SCOPES.put("get_policy", SCOPE_READ);
        CLIENT_FUNC_SCOPES.put("get_active_policy", SCOPE_READ);
        CLIENT_FUNC_SCOPES.put("list_notifications", SCOPE_READ);

        // --- PURGE SCOPE ---
        CLIENT_FUNC_SCOPES.put("list_purge_requests", SCOPE_PURGE);
        CLIENT_FUNC_SCOPES.put("update_purge_status", SCOPE_PURGE);
    }
    
    @Override
    public void destroy() {
        // Any cleanup of resources
    }

    static {
        // Static initialization if needed
    }

    /**
     * Reconstructs the scheme://host[:port] that this request itself was received on.
     * The console and API are served from the same webapp, so a browser that loaded
     * the console from e.g. http://192.168.1.50:8085 will send that same value as
     * Origin on its API calls — this is always safe to allow regardless of whether
     * the host used was localhost, a LAN IP, or a hostname.
     */
    private String selfOrigin(HttpServletRequest req) {
        String scheme = req.getScheme();
        String host = req.getServerName();
        int port = req.getServerPort();
        boolean isDefaultPort = ("http".equalsIgnoreCase(scheme) && port == 80)
                || ("https".equalsIgnoreCase(scheme) && port == 443);
        return scheme + "://" + host + (isDefaultPort ? "" : ":" + port);
    }

    /**
     * Returns true when the request Origin is acceptable.
     * Same-origin requests (the normal case, since the console and API share a host)
     * are always allowed. ALLOWED_ORIGINS is only needed for cross-origin access,
     * e.g. a separately hosted frontend.
     */
    private boolean isOriginAllowed(HttpServletRequest req) {
        String origin = req.getHeader("Origin");
        if (origin == null) return true;
        if (origin.equalsIgnoreCase(selfOrigin(req))) return true;
        String allowedOrigins = System.getenv("ALLOWED_ORIGINS");
        if (allowedOrigins == null || allowedOrigins.trim().isEmpty()) return false;
        for (String allowed : allowedOrigins.split(",")) {
            if (allowed.trim().equalsIgnoreCase(origin)) return true;
        }
        return false;
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain) throws IOException, ServletException {
        HttpServletRequest req = (HttpServletRequest) request;
        HttpServletResponse res = (HttpServletResponse) response;
        String method = req.getMethod();
        String uri = req.getRequestURI();
        String servletPath = req.getServletPath(); // e.g., /api/v1/user, /api/v1/policy

        // CORS — same-origin requests are always allowed; cross-origin callers must
        // appear in ALLOWED_ORIGINS. Echo back the specific matched origin (never the
        // raw env value) since Access-Control-Allow-Origin must be a single origin.
        String requestOrigin = req.getHeader("Origin");
        if (requestOrigin != null && isOriginAllowed(req)) {
            res.setHeader("Access-Control-Allow-Origin", requestOrigin);
            res.setHeader("Vary", "Origin");
        }
        res.setHeader("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS");
        res.setHeader("Access-Control-Allow-Headers", "Origin, Content-Type, Accept, Authorization, X-API-KEY");
        res.setHeader("Access-Control-Max-Age", "3600");

        // Security headers
        res.setHeader("Strict-Transport-Security", "max-age=31536000; includeSubDomains");
        res.setHeader("Content-Security-Policy", "default-src 'none'; script-src 'self'; connect-src 'self'; img-src 'self'; style-src 'self'");
        res.setHeader("X-Frame-Options", "DENY");
        res.setHeader("X-Content-Type-Options", "nosniff");
        res.setHeader("Permissions-Policy", "geolocation=(), microphone=(), camera=()");

        res.setCharacterEncoding("UTF-8");
        res.setContentType("application/json");

        // Security Context Routing
        // The Wallet Sync endpoint uses scoped tokens instead of master API keys.
        // We bypass the standard key validation for this specific path.
        // To do: Dont directly reference Wallet class here
        if (uri.contains("/client/wallet/sync")) {
            // Forward to Wallet Service logic
            // The Wallet service handles its own 'validateSyncToken' logic internally
            InputProcessor.processInput(req, res);
            executeAction("org.tsicoop.compass.service.v1.Wallet", req, res);
            return;
        }

        if ("GET".equalsIgnoreCase(method) && uri.contains("/admin/job")) {
            InputProcessor.processInput(req, res);
            InputProcessor.processAdminHeader(req, res);
            executeAction("org.tsicoop.compass.service.v1.Job", req, res);
            return;
        }

        // Handle OPTIONS preflight requests for CORS
        if ("OPTIONS".equalsIgnoreCase(method)) {
            res.setStatus(HttpServletResponse.SC_OK);
            return;
        }

        Properties apiRegistry = SystemConfig.getProcessorConfig(); // Assuming this loads servlet mappings
        // Properties config = SystemConfig.getAppConfig(); // Unused in original, keeping for template consistency

        // Check if the request URI starts with our API prefix
        if (!uri.startsWith(API_PREFIX)) {
            chain.doFilter(request, response); // Not an API call we manage, pass through
            return;
        }

        // Determine if it's an Admin or Client API call based on path
        String pathAfterApiPrefix = uri.substring(API_PREFIX.length()); // e.g., "user", "policy", "admin/user", "client/consent"
        String[] pathSegments = pathAfterApiPrefix.split(URL_DELIMITER);

        String apiCategory = null; // "admin" or "client"
        String serviceName = null; // "user", "policy", "consent" etc.

        if (pathSegments.length >= 1) {
            if (CLIENT_URI_PATH.equalsIgnoreCase(pathSegments[0])) {
                apiCategory = CLIENT_URI_PATH;
                if (pathSegments.length >= 2) {
                    serviceName = pathSegments[1]; // e.g., /api/v1/client/consent -> serviceName "consent"
                }
            } else if (ADMIN_URI_PATH.equalsIgnoreCase(pathSegments[0])){
                // If it's directly /api/v1/user or /api/v1/policy, assume it's an admin endpoint by default
                // Or, you could make it explicitly invalid if not prefixed with /admin or /client
                apiCategory = ADMIN_URI_PATH; // Default to admin if no explicit category
                if (pathSegments.length >= 2) {
                    serviceName = pathSegments[1]; // e.g., /api/v1/admin/policy -> serviceName "policy"
                }
            } else if (BOOTSTRAP_URI_PATH.equalsIgnoreCase(pathSegments[0])){
                // If it's directly /api/v1/user or /api/v1/policy, assume it's an admin endpoint by default
                // Or, you could make it explicitly invalid if not prefixed with /admin or /client
                apiCategory = BOOTSTRAP_URI_PATH; // Default to admin if no explicit category
                if (pathSegments.length >= 2) {
                    serviceName = pathSegments[1]; // e.g., /api/v1/admin/policy -> serviceName "policy"
                }
            }else{
                apiCategory = ADMIN_URI_PATH; // Default to admin if no explicit category
                serviceName = pathSegments[0];
            }
        }

        // Construct the full servlet path for lookup in apiRegistry
        // This assumes apiRegistry stores paths like "/api/v1/user" not "/api/v1/admin/user"
        // If your apiRegistry stores "/api/v1/admin/user", then use servletPath directly.
        String targetServletPath = API_PREFIX + (serviceName != null ? serviceName : "");
        if (!apiRegistry.containsKey(targetServletPath.trim())) {
            OutputProcessor.errorResponse(res, HttpServletResponse.SC_NOT_FOUND, "Not Found", "API endpoint not found: " + uri, uri);
            return;
        }

        String classname = apiRegistry.getProperty(targetServletPath.trim());
        if (classname == null) {
            OutputProcessor.errorResponse(res, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Configuration Error", "Servlet class not mapped for: " + uri, uri);
            return;
        }

        boolean authenticated = false;
        String errorMessage = "Authentication failed.";

        // --- Validate _func and specific permissions for POST requests ---
        if (!"POST".equalsIgnoreCase(method)) {
            res.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "Method Not Allowed");
            return;
        }

        // Origin validation: for admin browser requests, reject if Origin is present but not in allowlist.
        // Client API calls are server-to-server and typically have no Origin header — not checked.
        if (ADMIN_URI_PATH.equalsIgnoreCase(apiCategory) && !isOriginAllowed(req)) {
            OutputProcessor.errorResponse(res, HttpServletResponse.SC_FORBIDDEN, "Forbidden", "Origin not permitted.", uri);
            return;
        }

        // --- Authentication & Authorization ---
        try {
            InputProcessor.processInput(req, res);
            JSONObject inputJson = InputProcessor.getInput(req); // InputProcessor should parse and set this
            String func = (String) inputJson.get("_func");

            // Basic TSI Framework Validations
            if (inputJson == null) { // Should not happen if InputProcessor.validate passed
                OutputProcessor.errorResponse(res, HttpServletResponse.SC_BAD_REQUEST, "Bad Request", "Missing JSON request body.", uri);
                return;
            }
            if (func == null || func.trim().isEmpty()) {
                OutputProcessor.errorResponse(res, HttpServletResponse.SC_BAD_REQUEST, "Bad Request", "Missing required '_func' attribute in input JSON.", uri);
                return;
            }
            // Enforce _func whitelist for Client APIs
            if (CLIENT_URI_PATH.equalsIgnoreCase(apiCategory)) {
                if (!CLIENT_ALLOWED_FUNCS.contains(func.toLowerCase())) {
                    OutputProcessor.errorResponse(res, HttpServletResponse.SC_FORBIDDEN, "Forbidden", "Function '" + func + "' is not allowed for client API access.", uri);
                    return;
                }

                String requiredScope = CLIENT_FUNC_SCOPES.get(func.toLowerCase());
                // B. Authenticate Credentials (API Key/Secret)
                if (InputProcessor.processClientHeader(req, res)) {
                    // RBAC Verification
                    // InputProcessor.hasPermission checks if the API Key/Token possesses the required scope (READ/WRITE/PURGE)
                    if (InputProcessor.hasPermission(req, requiredScope)) {
                        authenticated = true;
                    }
                }
            } else if (ADMIN_URI_PATH.equalsIgnoreCase(apiCategory)) {
                if (ADMIN_NOAUTH_FUNCS.contains(func.toLowerCase())) {
                    authenticated = true;
                } else {
                    authenticated = InputProcessor.processAdminHeader(req, res);
                    //authenticated = true; // go easy for now
                }
            }else if (BOOTSTRAP_URI_PATH.equalsIgnoreCase(apiCategory)){
                authenticated = true;
            }else {
                // If no category specified, or unknown category, deny by default
                errorMessage = "API category not specified or recognized. Access denied.";
            }

            if (!authenticated) {
                OutputProcessor.errorResponse(res, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized", errorMessage, uri);
                return;
            }

            // Schema validation runs only after authentication, so an unauthenticated
            // caller can't enumerate request fields from the validator's error messages.
            if (!InputProcessor.validate(req, res)) {
                return; // Error response already sent by InputProcessor
            }

            // --- Vendor portal isolation ---
            // A VENDOR token (an outside party) may call only the vendor portal service. This is an explicit
            // rule rather than relying on NONE rows, because services missing from SERVICE_MODULE_MAP skip the
            // module check below, and so would any service added later.
            if (ADMIN_URI_PATH.equalsIgnoreCase(apiCategory)
                    && !ADMIN_NOAUTH_FUNCS.contains(func != null ? func.toLowerCase() : "")) {
                String callerRole = InputProcessor.getRole(req);
                boolean portalCall = "vendorportal".equalsIgnoreCase(serviceName);
                if ("VENDOR".equals(callerRole) && !portalCall) {
                    OutputProcessor.errorResponse(res, HttpServletResponse.SC_FORBIDDEN, "Forbidden",
                        "Vendor accounts can only use the vendor portal.", uri);
                    return;
                }
                if (portalCall && !"VENDOR".equals(callerRole)) {
                    OutputProcessor.errorResponse(res, HttpServletResponse.SC_FORBIDDEN, "Forbidden",
                        "The vendor portal is for vendor accounts only.", uri);
                    return;
                }
            }

            // --- Forced password-change gate ---
            // A token issued because the password had expired (see
            // JWTUtil.generateMustChangePasswordToken) may only call
            // change_password - everything else is blocked until a new
            // password is set, so the rest of the app never sees a session
            // running on an expired password.
            if (ADMIN_URI_PATH.equalsIgnoreCase(apiCategory)
                    && !ADMIN_NOAUTH_FUNCS.contains(func != null ? func.toLowerCase() : "")
                    && InputProcessor.mustChangePassword(req)
                    && !"change_password".equalsIgnoreCase(func)) {
                OutputProcessor.errorResponse(res, HttpServletResponse.SC_FORBIDDEN, "Forbidden",
                    "Your password has expired. Please set a new password to continue.", uri);
                return;
            }

            // --- Module-level RBAC enforcement ---
            // For authenticated admin requests that are not pre-auth funcs, check role_permissions.
            if (ADMIN_URI_PATH.equalsIgnoreCase(apiCategory)
                    && !ADMIN_NOAUTH_FUNCS.contains(func != null ? func.toLowerCase() : "")) {
                boolean opsHelpdeskFunc = "ops".equalsIgnoreCase(serviceName)
                        && func != null && OPS_HELPDESK_FUNCS.contains(func.toLowerCase());
                String module = opsHelpdeskFunc ? "helpdesk"
                        : SERVICE_MODULE_MAP.get(serviceName != null ? serviceName.toLowerCase() : "");
                if (module != null) {
                    String role = InputProcessor.getRole(req);
                    if (role != null) {
                        String permLevel = getPermissionLevel(role, module);
                        if ("NONE".equals(permLevel)) {
                            OutputProcessor.errorResponse(res, HttpServletResponse.SC_FORBIDDEN, "Forbidden",
                                "Your role does not have access to this module.", uri);
                            return;
                        }
                        // READ-level roles may call read-only functions only.
                        if ("READ".equals(permLevel) && !isReadOnlyFunc(func)) {
                            OutputProcessor.errorResponse(res, HttpServletResponse.SC_FORBIDDEN, "Forbidden",
                                "Your role has read-only access to this module.", uri);
                            return;
                        }
                    }
                }
            }

            // --- Delete operations are ADMIN-only ---
            if (ADMIN_URI_PATH.equalsIgnoreCase(apiCategory)
                    && func != null && func.toLowerCase().startsWith("delete_")) {
                String role = InputProcessor.getRole(req);
                if (!"ADMIN".equals(role)) {
                    OutputProcessor.errorResponse(res, HttpServletResponse.SC_FORBIDDEN, "Forbidden",
                        "Only administrators can perform delete operations.", uri);
                    return;
                }
            }

            // --- Instantiate and execute Servlet ---
            Action action = ((Action) Class.forName(classname).getConstructor().newInstance());

            // The service's own validate method (e.g., checking method, specific input fields)
            boolean validRequest = action.validate(method, req, res);
            if (validRequest) {
                action.post(req, res);
            }
        } catch (Exception e) { // Catch any other unexpected exceptions
            e.printStackTrace();
            OutputProcessor.errorResponse(res, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Internal Server Error", "An unexpected error occurred: " + e.getMessage(), uri);
        }
    }

    @Override
    public void init(FilterConfig filterConfig) throws ServletException {
        SystemConfig.loadProcessorConfig(filterConfig.getServletContext()); // Assuming this method name
        System.out.println("Loaded TSI Processor Config");
        SystemConfig.loadAppConfig(filterConfig.getServletContext());
        System.out.println("Loaded TSI App Config");
        JSONSchemaValidator.createInstance(filterConfig.getServletContext());
        System.out.println("Loaded TSI Schema Validator");
        System.out.println("TSI Compass service started in " + System.getenv("TSI_COMPASS_ENV") + " environment");
    }

    private void executeAction(String className, HttpServletRequest req, HttpServletResponse res) throws ServletException {
        try {
            Action action = (Action) Class.forName(className).getConstructor().newInstance();
            action.post(req, res);
        } catch (ReflectiveOperationException | ClassCastException e) {
            throw new ServletException("Unable to load action: " + className, e);
        }
    }
}

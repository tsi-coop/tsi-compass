package org.tsicoop.compass.service.v1;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.json.simple.JSONObject;
import org.tsicoop.compass.framework.Action;
import org.tsicoop.compass.framework.EventLog;
import org.tsicoop.compass.framework.InputProcessor;
import org.tsicoop.compass.framework.JWTUtil;
import org.tsicoop.compass.framework.LoginRateLimiter;
import org.tsicoop.compass.framework.PortalConfig;
import org.tsicoop.compass.framework.OutputProcessor;
import org.tsicoop.compass.framework.PasswordHasher;
import org.tsicoop.compass.framework.PoolDB;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

public class User implements Action {

    @Override
    public void post(HttpServletRequest req, HttpServletResponse res) {
        try {
            JSONObject input = InputProcessor.getInput(req);
            String func = (String) input.get("_func");
            if (func == null || func.trim().isEmpty()) {
                OutputProcessor.errorResponse(res, 400, "Bad Request", "Missing _func", req.getRequestURI());
                return;
            }
            switch (func.toLowerCase()) {
                case "login":
                    login(req, res, input);
                    break;
                case "logout":
                    logout(req, res);
                    break;
                case "change_password":
                    changePassword(req, res, input);
                    break;
                default:
                    OutputProcessor.errorResponse(res, 400, "Bad Request", "Unknown function: " + func, req.getRequestURI());
            }
        } catch (Exception e) {
            OutputProcessor.errorResponse(res, 500, "Internal Error", e.getMessage(), req.getRequestURI());
        }
    }

    @Override
    public boolean validate(String method, HttpServletRequest req, HttpServletResponse res) {
        return "POST".equalsIgnoreCase(method);
    }

    @SuppressWarnings("unchecked")
    private void login(HttpServletRequest req, HttpServletResponse res, JSONObject input) throws Exception {
        String email = (String) input.get("email");
        String password = (String) input.get("password");

        if (isBlank(email) || isBlank(password)) {
            OutputProcessor.errorResponse(res, 400, "Bad Request", "Email and password are required", req.getRequestURI());
            return;
        }

        // Throttle repeated attempts. Keyed on client address plus email so one noisy address cannot lock
        // everyone out when many users share a proxy, while a guessing run against one account is still stopped.
        String limiterKey = LoginRateLimiter.getClientIp(req) + "|" + email.toLowerCase().trim();
        if (!LoginRateLimiter.isAllowed(limiterKey)) {
            OutputProcessor.errorResponse(res, 429, "Too Many Requests", "Too many sign-in attempts. Please wait a few minutes and try again.", req.getRequestURI());
            return;
        }

        PoolDB pool = null;
        Connection conn = null;
        PreparedStatement pstmt = null;
        ResultSet rs = null;

        try {
            pool = new PoolDB();
            conn = pool.getConnection();
            pstmt = conn.prepareStatement(
                "SELECT password_hash, username, role, password_changed_at FROM users WHERE email = ? AND status = 'ACTIVE'"
            );
            pstmt.setString(1, email.toLowerCase().trim());
            rs = pstmt.executeQuery();

            // Use the same error message for both "not found" and "wrong password" to prevent user enumeration
            if (!rs.next() || !new PasswordHasher().checkPassword(password, rs.getString("password_hash"))) {
                OutputProcessor.errorResponse(res, 401, "Unauthorized", "Invalid email or password", req.getRequestURI());
                return;
            }

            String username = rs.getString("username");
            String role = rs.getString("role");
            java.sql.Timestamp passwordChangedAt = rs.getTimestamp("password_changed_at");
            if ("VENDOR".equals(role) && !PortalConfig.vendorPortalEnabled()) {
                // Same message as a failed login so the switch does not reveal which accounts exist.
                OutputProcessor.errorResponse(res, 401, "Unauthorized", "Invalid email or password", req.getRequestURI());
                return;
            }
            LoginRateLimiter.recordSuccess(limiterKey);

            // VENDOR is excluded: InterceptingFilter restricts vendor tokens to
            // the vendor portal service only, so they could never reach
            // change_password on the "user" service anyway, and vendor
            // credentials already have their own admin-driven reset path
            // (Tprm.java resetVendorUserPassword).
            boolean passwordExpired = !"VENDOR".equals(role) && isPasswordExpired(conn, passwordChangedAt);

            try { pool.cleanup(rs, pstmt, null); } catch (Exception ignored) {}
            rs = null; pstmt = null;

            JSONObject result = new JSONObject();
            result.put("success", true);
            result.put("username", username);
            result.put("role", role);

            if (passwordExpired) {
                String restrictedToken = JWTUtil.generateMustChangePasswordToken(email.toLowerCase().trim(), username, role);
                result.put("password_expired", true);
                result.put("token", restrictedToken);
                OutputProcessor.send(res, 200, result);
                return;
            }

            String token = JWTUtil.generateToken(email.toLowerCase().trim(), username, role);

            // Load module permissions for this role on the same connection so the
            // frontend can enforce RBAC without a second round-trip.
            JSONObject permissions = new JSONObject();
            pstmt = conn.prepareStatement(
                "SELECT module, permission_level FROM role_permissions WHERE role = ?"
            );
            pstmt.setString(1, role);
            rs = pstmt.executeQuery();
            while (rs.next()) {
                permissions.put(rs.getString("module"), rs.getString("permission_level"));
            }

            result.put("token", token);
            result.put("permissions", permissions);
            InputProcessor.setConsoleSessionCookie(res, token);
            OutputProcessor.send(res, 200, result);

        } finally {
            if (pool != null) {
                try { pool.cleanup(rs, pstmt, conn); } catch (Exception ignored) {}
            }
        }
    }

    // business_settings.password_expiry_days: 0 (or missing/unparseable) disables
    // expiry entirely, so existing deployments are unaffected until an ADMIN opts in.
    // A null passwordChangedAt (shouldn't happen post-migration, but defensive) never expires.
    private boolean isPasswordExpired(Connection conn, java.sql.Timestamp passwordChangedAt) throws Exception {
        if (passwordChangedAt == null) return false;
        PreparedStatement p = null; ResultSet rs = null;
        try {
            p = conn.prepareStatement("SELECT setting_value FROM business_settings WHERE setting_key = 'password_expiry_days'");
            rs = p.executeQuery();
            int expiryDays = 0;
            if (rs.next()) {
                try { expiryDays = Integer.parseInt(rs.getString(1).trim()); } catch (Exception ignored) {}
            }
            if (expiryDays <= 0) return false;
            long expiryMillis = expiryDays * 24L * 60 * 60 * 1000;
            return (System.currentTimeMillis() - passwordChangedAt.getTime()) >= expiryMillis;
        } finally {
            try { if (rs != null) rs.close(); } catch (Exception ignored) {}
            try { if (p != null) p.close(); } catch (Exception ignored) {}
        }
    }

    /**
     * Self-service password change. Requires the caller's current password
     * (proves identity even on a normal, non-expired session) and issues a
     * fresh normal token in the response - the restricted
     * MUST_CHANGE_PASSWORD token used to reach this endpoint when the
     * password had expired is good for nothing else and expires in minutes.
     */
    @SuppressWarnings("unchecked")
    private void changePassword(HttpServletRequest req, HttpServletResponse res, JSONObject input) throws Exception {
        String email = InputProcessor.getEmail(req);
        String currentPassword = (String) input.get("current_password");
        String newPassword = (String) input.get("new_password");

        if (isBlank(currentPassword) || isBlank(newPassword)) {
            OutputProcessor.errorResponse(res, 400, "Bad Request", "current_password and new_password are required", req.getRequestURI());
            return;
        }
        if (newPassword.length() < 10) {
            OutputProcessor.errorResponse(res, 400, "Bad Request", "Password must be at least 10 characters", req.getRequestURI());
            return;
        }

        PoolDB pool = null; Connection conn = null; PreparedStatement pstmt = null; ResultSet rs = null;
        try {
            pool = new PoolDB(); conn = pool.getConnection();
            pstmt = conn.prepareStatement("SELECT password_hash, username, role FROM users WHERE email = ? AND status = 'ACTIVE'");
            pstmt.setString(1, email);
            rs = pstmt.executeQuery();
            if (!rs.next() || !new PasswordHasher().checkPassword(currentPassword, rs.getString("password_hash"))) {
                OutputProcessor.errorResponse(res, 401, "Unauthorized", "Current password is incorrect", req.getRequestURI());
                return;
            }
            String username = rs.getString("username");
            String role = rs.getString("role");
            try { pool.cleanup(rs, pstmt, null); } catch (Exception ignored) {}
            rs = null; pstmt = null;

            String newHash = new PasswordHasher().hashPassword(newPassword);
            pstmt = conn.prepareStatement("UPDATE users SET password_hash = ?, password_changed_at = now() WHERE email = ?");
            pstmt.setString(1, newHash);
            pstmt.setString(2, email);
            pstmt.executeUpdate();
            try { pool.cleanup(null, pstmt, null); } catch (Exception ignored) {}
            pstmt = null;

            String token = JWTUtil.generateToken(email, username, role);

            JSONObject permissions = new JSONObject();
            pstmt = conn.prepareStatement("SELECT module, permission_level FROM role_permissions WHERE role = ?");
            pstmt.setString(1, role);
            rs = pstmt.executeQuery();
            while (rs.next()) {
                permissions.put(rs.getString("module"), rs.getString("permission_level"));
            }

            JSONObject result = new JSONObject();
            result.put("success", true);
            result.put("token", token);
            result.put("username", username);
            result.put("role", role);
            result.put("permissions", permissions);
            InputProcessor.setConsoleSessionCookie(res, token);
            OutputProcessor.send(res, 200, result);

            EventLog.log(email, "PASSWORD_CHANGED_SELF_SERVICE", "{}");
        } finally {
            if (pool != null) {
                try { pool.cleanup(rs, pstmt, conn); } catch (Exception ignored) {}
            }
        }
    }

    /**
     * Clears the console session cookie and revokes its token. Deliberately callable
     * without a valid Bearer token: the browser's cookie is all that is needed to sign out.
     */
    @SuppressWarnings("unchecked")
    private void logout(HttpServletRequest req, HttpServletResponse res) {
        jakarta.servlet.http.Cookie[] cookies = req.getCookies();
        if (cookies != null) {
            for (jakarta.servlet.http.Cookie c : cookies) {
                if (InputProcessor.CONSOLE_SESSION_COOKIE.equals(c.getName()) && JWTUtil.isTokenValid(c.getValue())) {
                    String jti = JWTUtil.getJtiFromToken(c.getValue());
                    java.util.Date expiry = JWTUtil.getExpiryFromToken(c.getValue());
                    if (jti != null && expiry != null) org.tsicoop.compass.framework.TokenBlocklist.revoke(jti, expiry.getTime());
                }
            }
        }
        InputProcessor.clearConsoleSessionCookie(res);
        JSONObject out = new JSONObject();
        out.put("success", true);
        OutputProcessor.send(res, 200, out);
    }

    private boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }
}

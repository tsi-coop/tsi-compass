package org.tsicoop.compass.service.v1;

import org.tsicoop.compass.framework.Action;
import org.tsicoop.compass.framework.EventLog;
import org.tsicoop.compass.framework.InputProcessor;
import org.tsicoop.compass.framework.OutputProcessor;
import org.tsicoop.compass.framework.PoolDB;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Message Groups: admin-defined bundles of specific users (not roles - a
 * separate structure from the ticket team routing in Operations.java) who
 * can post to and read a shared, append-only message thread. Every user is
 * always a member of the one is_default=true group ("All Group" - see
 * db/26_message_groups.sql) and cannot leave it.
 *
 * v1 is refresh-based, not live-push: opening a group fetches its history;
 * a new post fans out one row per other member via Notification.emitToGroup,
 * landing in the existing notification bell - there is no websocket/polling
 * layer in this app to push messages live. Posts are plain text, append-only
 * (no edit/delete/attachments/threading in v1).
 *
 * Group creation and membership management are admin-only; every other
 * action is scoped to groups the caller is actually a member of, checked
 * server-side against message_group_members - never trusted from the request.
 */
public class MessageGroups implements Action {

    @Override
    public void post(HttpServletRequest req, HttpServletResponse res) {
        try {
            JSONObject input = InputProcessor.getInput(req);
            String func = (String) input.get("_func");
            if (func == null || func.trim().isEmpty()) {
                OutputProcessor.errorResponse(res, 400, "Bad Request", "Missing _func", req.getRequestURI()); return;
            }
            String role = InputProcessor.getRole(req);
            UUID selfId = InputProcessor.getAuthenticatedUserId(req);
            if (role == null || selfId == null) {
                OutputProcessor.errorResponse(res, 401, "Unauthorized", "Could not resolve authenticated user", req.getRequestURI()); return;
            }

            switch (func.toLowerCase()) {
                case "list_my_groups":      OutputProcessor.send(res, 200, listMyGroups(selfId));     break;
                case "list_group_messages": listGroupMessages(req, res, input, selfId);               break;
                case "post_group_message":  postGroupMessage(req, res, input, selfId);                break;
                case "get_group_message_attachment": getGroupMessageAttachment(req, res, input, selfId); break;
                case "list_all_groups":
                    if (!requireAdmin(req, res, role)) return;
                    OutputProcessor.send(res, 200, listAllGroups());
                    break;
                case "list_group_members":
                    if (!requireAdmin(req, res, role)) return;
                    listGroupMembers(req, res, input);
                    break;
                case "create_group":
                    if (!requireAdmin(req, res, role)) return;
                    createGroup(req, res, input);
                    break;
                case "update_group":
                    if (!requireAdmin(req, res, role)) return;
                    updateGroup(req, res, input);
                    break;
                case "add_group_member":
                    if (!requireAdmin(req, res, role)) return;
                    addGroupMember(req, res, input);
                    break;
                case "remove_group_member":
                    if (!requireAdmin(req, res, role)) return;
                    removeGroupMember(req, res, input);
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

    private boolean isBlank(String s) { return s == null || s.trim().isEmpty(); }

    private boolean requireAdmin(HttpServletRequest req, HttpServletResponse res, String role) {
        if (!"ADMIN".equals(role)) {
            OutputProcessor.errorResponse(res, 403, "Forbidden", "Admin role required", req.getRequestURI());
            return false;
        }
        return true;
    }

    // Every user is implicitly a member of the default ("All Group") group,
    // seeded on account creation - called from Platform.provisionUser and
    // Supervisor.provisionTeamUser right after the new user row is inserted,
    // on the same connection/transaction. Never called for VENDOR accounts:
    // InterceptingFilter already restricts vendor tokens to the vendor-portal
    // service only, so a VENDOR could never reach this service anyway.
    public static void addToDefaultGroup(Connection conn, UUID userId) throws Exception {
        PreparedStatement p = null;
        try {
            p = conn.prepareStatement(
                "INSERT INTO message_group_members (group_id, user_id) " +
                "SELECT id, ? FROM message_groups WHERE is_default = true " +
                "ON CONFLICT DO NOTHING"
            );
            p.setObject(1, userId);
            p.executeUpdate();
        } finally {
            try { if (p != null) p.close(); } catch (Exception ignored) {}
        }
    }

    // -------------------------------------------------------------------------
    // Member-facing
    // -------------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    private JSONObject listMyGroups(UUID selfId) throws Exception {
        PoolDB pool = null; Connection conn = null; PreparedStatement p = null; ResultSet rs = null;
        JSONArray groups = new JSONArray();
        try {
            pool = new PoolDB(); conn = pool.getConnection();
            p = conn.prepareStatement(
                "SELECT mg.id::text, mg.name, mg.is_default " +
                "FROM message_groups mg JOIN message_group_members mgm ON mgm.group_id = mg.id " +
                "WHERE mgm.user_id = ? AND mg.is_active = TRUE " +
                "ORDER BY mg.is_default DESC, mg.name"
            );
            p.setObject(1, selfId);
            rs = p.executeQuery();
            while (rs.next()) {
                JSONObject g = new JSONObject();
                g.put("id", rs.getString("id"));
                g.put("name", rs.getString("name"));
                g.put("is_default", rs.getBoolean("is_default"));
                groups.add(g);
            }
        } finally { if (pool != null) try { pool.cleanup(rs, p, conn); } catch (Exception i) {} }
        JSONObject result = new JSONObject(); result.put("success", true); result.put("groups", groups); return result;
    }

    // true if selfId is a member of groupId - every member-facing read/write
    // below checks this server-side rather than trusting the request.
    private boolean isMember(Connection conn, UUID groupId, UUID selfId) throws Exception {
        PreparedStatement p = null; ResultSet rs = null;
        try {
            p = conn.prepareStatement("SELECT 1 FROM message_group_members WHERE group_id = ? AND user_id = ?");
            p.setObject(1, groupId); p.setObject(2, selfId);
            rs = p.executeQuery();
            return rs.next();
        } finally {
            try { if (rs != null) rs.close(); } catch (Exception ignored) {}
            try { if (p != null) p.close(); } catch (Exception ignored) {}
        }
    }

    @SuppressWarnings("unchecked")
    private void listGroupMessages(HttpServletRequest req, HttpServletResponse res, JSONObject input, UUID selfId) throws Exception {
        String groupIdStr = (String) input.get("group_id");
        if (isBlank(groupIdStr)) { OutputProcessor.errorResponse(res, 400, "Bad Request", "group_id is required", req.getRequestURI()); return; }
        UUID groupId;
        try { groupId = UUID.fromString(groupIdStr); }
        catch (Exception e) { OutputProcessor.errorResponse(res, 400, "Bad Request", "group_id must be a valid id", req.getRequestURI()); return; }

        PoolDB pool = null; Connection conn = null; PreparedStatement p = null; ResultSet rs = null;
        JSONArray messages = new JSONArray();
        try {
            pool = new PoolDB(); conn = pool.getConnection();
            if (!isMember(conn, groupId, selfId)) {
                OutputProcessor.errorResponse(res, 403, "Forbidden", "You are not a member of this group", req.getRequestURI()); return;
            }
            // Last 100 messages, oldest first - a thread view, not a paged list.
            // v1 keeps this simple; revisit if a group's history ever outgrows it.
            // At most one attachment per message (see group_message_attachments),
            // so a plain LEFT JOIN is enough - no fan-out/aggregation needed.
            p = conn.prepareStatement(
                "SELECT * FROM (" +
                "  SELECT gm.id::text, gm.sender_id::text, u.username AS sender_name, gm.body, " +
                "  TO_CHAR(gm.created_at AT TIME ZONE 'UTC', 'YYYY-MM-DD\"T\"HH24:MI:SS\"Z\"') AS created_at, " +
                "  a.id::text AS attachment_id, a.file_name AS attachment_name " +
                "  FROM group_messages gm LEFT JOIN users u ON u.id = gm.sender_id " +
                "  LEFT JOIN group_message_attachments a ON a.message_id = gm.id " +
                "  WHERE gm.group_id = ? ORDER BY gm.created_at DESC LIMIT 100" +
                ") t ORDER BY created_at ASC"
            );
            p.setObject(1, groupId);
            rs = p.executeQuery();
            while (rs.next()) {
                JSONObject m = new JSONObject();
                m.put("id", rs.getString("id"));
                m.put("sender_id", rs.getString("sender_id"));
                m.put("sender_name", rs.getString("sender_name"));
                m.put("body", rs.getString("body"));
                m.put("created_at", rs.getString("created_at"));
                m.put("attachment_id", rs.getString("attachment_id"));
                m.put("attachment_name", rs.getString("attachment_name"));
                messages.add(m);
            }
        } finally { if (pool != null) try { pool.cleanup(rs, p, conn); } catch (Exception i) {} }
        JSONObject result = new JSONObject(); result.put("success", true); result.put("messages", messages);
        OutputProcessor.send(res, 200, result);
    }

    // Same allow-list/size limit as ticket and change-request attachments
    // (Operations.java's ATTACHMENT_EXTENSIONS) - images, PDFs, and common
    // office docs, kept in sync by hand since each service validates its
    // own uploads independently.
    private static final Set<String> ATTACHMENT_EXTENSIONS = new HashSet<>(Arrays.asList(
        ".pdf", ".doc", ".docx", ".xls", ".xlsx", ".ppt", ".pptx",
        ".png", ".jpg", ".jpeg", ".gif", ".webp", ".zip", ".txt", ".csv"
    ));
    private static final int MAX_ATTACHMENT_BYTES = 10 * 1024 * 1024; // 10 MB

    @SuppressWarnings("unchecked")
    private void postGroupMessage(HttpServletRequest req, HttpServletResponse res, JSONObject input, UUID selfId) throws Exception {
        String groupIdStr = (String) input.get("group_id");
        String body = (String) input.get("body");
        String fileName = (String) input.get("file_name");
        String fileData = (String) input.get("file_data");
        boolean hasFile = !isBlank(fileName) && !isBlank(fileData);
        if (isBlank(groupIdStr) || (isBlank(body) && !hasFile)) {
            OutputProcessor.errorResponse(res, 400, "Bad Request", "group_id and (body or a file) are required", req.getRequestURI()); return;
        }
        UUID groupId;
        try { groupId = UUID.fromString(groupIdStr); }
        catch (Exception e) { OutputProcessor.errorResponse(res, 400, "Bad Request", "group_id must be a valid id", req.getRequestURI()); return; }

        String safeName = null; String ext = null; byte[] fileBytes = null;
        if (hasFile) {
            safeName = new File(fileName).getName();
            int dot = safeName.lastIndexOf('.');
            ext = dot >= 0 ? safeName.substring(dot).toLowerCase() : "";
            if (!ATTACHMENT_EXTENSIONS.contains(ext)) {
                OutputProcessor.errorResponse(res, 400, "Bad Request", "File type not allowed: " + ext, req.getRequestURI()); return;
            }
            String raw = fileData.contains(",") ? fileData.substring(fileData.indexOf(',') + 1) : fileData;
            try { fileBytes = Base64.getDecoder().decode(raw.trim()); }
            catch (Exception e) { OutputProcessor.errorResponse(res, 400, "Bad Request", "Invalid base64 content", req.getRequestURI()); return; }
            if (fileBytes.length > MAX_ATTACHMENT_BYTES) {
                OutputProcessor.errorResponse(res, 400, "Bad Request",
                    "File exceeds the " + (MAX_ATTACHMENT_BYTES / (1024 * 1024)) + "MB attachment size limit", req.getRequestURI());
                return;
            }
        }

        PoolDB pool = null; Connection conn = null; PreparedStatement p = null; ResultSet rs = null;
        String groupName = null; String newId = null;
        try {
            pool = new PoolDB(); conn = pool.getConnection();
            if (!isMember(conn, groupId, selfId)) {
                OutputProcessor.errorResponse(res, 403, "Forbidden", "You are not a member of this group", req.getRequestURI()); return;
            }
            p = conn.prepareStatement("SELECT name FROM message_groups WHERE id = ? AND is_active = TRUE");
            p.setObject(1, groupId);
            rs = p.executeQuery();
            if (!rs.next()) { OutputProcessor.errorResponse(res, 404, "Not Found", "Group not found or no longer active", req.getRequestURI()); return; }
            groupName = rs.getString(1);
            try { pool.cleanup(rs, p, null); } catch (Exception ignored) {}
            rs = null; p = null;

            p = conn.prepareStatement("INSERT INTO group_messages (group_id, sender_id, body) VALUES (?, ?, ?) RETURNING id::text");
            p.setObject(1, groupId); p.setObject(2, selfId); p.setString(3, body == null ? "" : body.trim());
            rs = p.executeQuery();
            if (rs.next()) newId = rs.getString(1);
            try { pool.cleanup(rs, p, null); } catch (Exception ignored) {}
            rs = null; p = null;

            if (hasFile && newId != null) {
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                byte[] hash = digest.digest(fileBytes);
                StringBuilder sb = new StringBuilder();
                for (byte b : hash) { String h = Integer.toHexString(0xff & b); if (h.length() == 1) sb.append('0'); sb.append(h); }
                String checksum = sb.toString();

                String uploadDir = System.getenv("TSI_EXPORT_PATH");
                if (isBlank(uploadDir)) uploadDir = System.getProperty("user.home") + "/.tsi-compass/exports";
                File dir = new File(uploadDir + "/group_message_attachments");
                if (!dir.exists() && !dir.mkdirs()) {
                    OutputProcessor.errorResponse(res, 500, "Internal Error", "Cannot create upload directory", req.getRequestURI()); return;
                }
                File dest = new File(dir, UUID.randomUUID().toString() + ext);
                try (FileOutputStream fos = new FileOutputStream(dest)) { fos.write(fileBytes); }

                p = conn.prepareStatement(
                    "INSERT INTO group_message_attachments (message_id, file_name, file_path, sha256_checksum, uploaded_by) " +
                    "VALUES (?::uuid, ?, ?, ?, ?)"
                );
                p.setString(1, newId); p.setString(2, safeName);
                p.setString(3, dest.getAbsolutePath()); p.setString(4, checksum); p.setObject(5, selfId);
                p.executeUpdate();
            }
        } finally { if (pool != null) try { pool.cleanup(rs, p, conn); } catch (Exception i) {} }

        JSONObject result = new JSONObject(); result.put("success", true); result.put("id", newId);
        OutputProcessor.send(res, 200, result);

        String senderName = InputProcessor.getName(req);
        String notifyBody = isBlank(body) ? "sent an attachment" : body.trim();
        Notification.emitToGroup(groupId, "GROUP_MESSAGE_POSTED", groupName,
            (isBlank(senderName) ? "Someone" : senderName) + ": " + notifyBody,
            "message-groups.html", groupId, selfId);
    }

    @SuppressWarnings("unchecked")
    private void getGroupMessageAttachment(HttpServletRequest req, HttpServletResponse res, JSONObject input, UUID selfId) throws Exception {
        String id = (String) input.get("id");
        if (isBlank(id)) { OutputProcessor.errorResponse(res, 400, "Bad Request", "id is required", req.getRequestURI()); return; }

        PoolDB pool = null; Connection conn = null; PreparedStatement p = null; ResultSet rs = null;
        try {
            pool = new PoolDB(); conn = pool.getConnection();
            p = conn.prepareStatement(
                "SELECT a.file_name, a.file_path, gm.group_id::text FROM group_message_attachments a " +
                "JOIN group_messages gm ON gm.id = a.message_id WHERE a.id = ?::uuid"
            );
            p.setString(1, id);
            rs = p.executeQuery();
            if (!rs.next()) { OutputProcessor.errorResponse(res, 404, "Not Found", "Attachment not found", req.getRequestURI()); return; }
            String fileName = rs.getString("file_name");
            String filePath = rs.getString("file_path");
            UUID groupId = UUID.fromString(rs.getString("group_id"));
            if (!isMember(conn, groupId, selfId)) {
                OutputProcessor.errorResponse(res, 403, "Forbidden", "You are not a member of this group", req.getRequestURI()); return;
            }
            File file = new File(filePath);
            if (!file.exists() || !file.isFile()) {
                OutputProcessor.errorResponse(res, 404, "Not Found", "File not found on server", req.getRequestURI()); return;
            }
            byte[] bytes = java.nio.file.Files.readAllBytes(file.toPath());
            JSONObject result = new JSONObject(); result.put("success", true);
            result.put("file_name", fileName);
            result.put("file_data", Base64.getEncoder().encodeToString(bytes));
            OutputProcessor.send(res, 200, result);
        } finally { if (pool != null) try { pool.cleanup(rs, p, conn); } catch (Exception i) {} }
    }

    // -------------------------------------------------------------------------
    // Admin-only: group CRUD and membership
    // -------------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    private JSONObject listAllGroups() throws Exception {
        PoolDB pool = null; Connection conn = null; PreparedStatement p = null; ResultSet rs = null;
        JSONArray groups = new JSONArray();
        try {
            pool = new PoolDB(); conn = pool.getConnection();
            p = conn.prepareStatement(
                "SELECT mg.id::text, mg.name, mg.is_active, mg.is_default, mg.created_at::text, " +
                "(SELECT COUNT(*) FROM message_group_members mgm WHERE mgm.group_id = mg.id) AS member_count " +
                "FROM message_groups mg ORDER BY mg.is_default DESC, mg.name"
            );
            rs = p.executeQuery();
            while (rs.next()) {
                JSONObject g = new JSONObject();
                g.put("id", rs.getString("id"));
                g.put("name", rs.getString("name"));
                g.put("is_active", rs.getBoolean("is_active"));
                g.put("is_default", rs.getBoolean("is_default"));
                g.put("created_at", rs.getString("created_at"));
                g.put("member_count", rs.getLong("member_count"));
                groups.add(g);
            }
        } finally { if (pool != null) try { pool.cleanup(rs, p, conn); } catch (Exception i) {} }
        JSONObject result = new JSONObject(); result.put("success", true); result.put("groups", groups); return result;
    }

    @SuppressWarnings("unchecked")
    private void listGroupMembers(HttpServletRequest req, HttpServletResponse res, JSONObject input) throws Exception {
        String groupId = (String) input.get("group_id");
        if (isBlank(groupId)) { OutputProcessor.errorResponse(res, 400, "Bad Request", "group_id is required", req.getRequestURI()); return; }
        PoolDB pool = null; Connection conn = null; PreparedStatement p = null; ResultSet rs = null;
        JSONArray members = new JSONArray();
        try {
            pool = new PoolDB(); conn = pool.getConnection();
            p = conn.prepareStatement(
                "SELECT u.id::text, u.username, u.email FROM message_group_members mgm " +
                "JOIN users u ON u.id = mgm.user_id WHERE mgm.group_id = ?::uuid ORDER BY u.username"
            );
            p.setString(1, groupId);
            rs = p.executeQuery();
            while (rs.next()) {
                JSONObject m = new JSONObject();
                m.put("id", rs.getString("id"));
                m.put("username", rs.getString("username"));
                m.put("email", rs.getString("email"));
                members.add(m);
            }
        } finally { if (pool != null) try { pool.cleanup(rs, p, conn); } catch (Exception i) {} }
        JSONObject result = new JSONObject(); result.put("success", true); result.put("members", members);
        OutputProcessor.send(res, 200, result);
    }

    @SuppressWarnings("unchecked")
    private void createGroup(HttpServletRequest req, HttpServletResponse res, JSONObject input) throws Exception {
        String name = (String) input.get("name");
        if (isBlank(name)) { OutputProcessor.errorResponse(res, 400, "Bad Request", "name is required", req.getRequestURI()); return; }

        PoolDB pool = null; Connection conn = null; PreparedStatement p = null; ResultSet rs = null;
        try {
            pool = new PoolDB(); conn = pool.getConnection();
            // is_default is never set here - there is exactly one default
            // group, seeded by db/26_message_groups.sql, never created fresh.
            p = conn.prepareStatement("INSERT INTO message_groups (name) VALUES (?) RETURNING id::text");
            p.setString(1, name.trim());
            rs = p.executeQuery();
            String newId = rs.next() ? rs.getString(1) : null;

            JSONObject result = new JSONObject(); result.put("success", true); result.put("id", newId);
            OutputProcessor.send(res, 200, result);

            JSONObject ctx = new JSONObject(); ctx.put("group_id", newId); ctx.put("name", name.trim());
            EventLog.log(InputProcessor.getEmail(req), "MESSAGE_GROUP_CREATED", ctx.toJSONString());
        } catch (Exception e) {
            String msg = e.getMessage() != null ? e.getMessage().toLowerCase() : "";
            if (msg.contains("unique") || msg.contains("duplicate")) {
                OutputProcessor.errorResponse(res, 409, "Conflict", "A group with that name already exists", req.getRequestURI());
            } else { throw e; }
        } finally { if (pool != null) try { pool.cleanup(rs, p, conn); } catch (Exception i) {} }
    }

    @SuppressWarnings("unchecked")
    private void updateGroup(HttpServletRequest req, HttpServletResponse res, JSONObject input) throws Exception {
        String id = (String) input.get("id");
        String name = (String) input.get("name");
        Object isActiveObj = input.get("is_active");
        if (isBlank(id)) { OutputProcessor.errorResponse(res, 400, "Bad Request", "id is required", req.getRequestURI()); return; }

        PoolDB pool = null; Connection conn = null; PreparedStatement p = null; ResultSet rs = null;
        try {
            pool = new PoolDB(); conn = pool.getConnection();
            if (Boolean.FALSE.equals(isActiveObj)) {
                p = conn.prepareStatement("SELECT is_default FROM message_groups WHERE id = ?::uuid");
                p.setString(1, id);
                rs = p.executeQuery();
                if (rs.next() && rs.getBoolean(1)) {
                    OutputProcessor.errorResponse(res, 400, "Bad Request", "The default group cannot be deactivated", req.getRequestURI()); return;
                }
                try { pool.cleanup(rs, p, null); } catch (Exception ignored) {}
                rs = null; p = null;
            }

            p = conn.prepareStatement(
                "UPDATE message_groups SET name = COALESCE(?, name), is_active = COALESCE(?, is_active) WHERE id = ?::uuid"
            );
            p.setString(1, isBlank(name) ? null : name.trim());
            if (isActiveObj instanceof Boolean) p.setBoolean(2, (Boolean) isActiveObj);
            else p.setNull(2, java.sql.Types.BOOLEAN);
            p.setString(3, id);
            p.executeUpdate();

            JSONObject result = new JSONObject(); result.put("success", true);
            OutputProcessor.send(res, 200, result);

            JSONObject ctx = new JSONObject(); ctx.put("group_id", id);
            if (!isBlank(name)) ctx.put("name", name.trim());
            if (isActiveObj instanceof Boolean) ctx.put("is_active", isActiveObj);
            EventLog.log(InputProcessor.getEmail(req), "MESSAGE_GROUP_UPDATED", ctx.toJSONString());
        } catch (Exception e) {
            String msg = e.getMessage() != null ? e.getMessage().toLowerCase() : "";
            if (msg.contains("unique") || msg.contains("duplicate")) {
                OutputProcessor.errorResponse(res, 409, "Conflict", "A group with that name already exists", req.getRequestURI());
            } else { throw e; }
        } finally { if (pool != null) try { pool.cleanup(rs, p, conn); } catch (Exception i) {} }
    }

    @SuppressWarnings("unchecked")
    private void addGroupMember(HttpServletRequest req, HttpServletResponse res, JSONObject input) throws Exception {
        String groupId = (String) input.get("group_id");
        String userId = (String) input.get("user_id");
        if (isBlank(groupId) || isBlank(userId)) {
            OutputProcessor.errorResponse(res, 400, "Bad Request", "group_id and user_id are required", req.getRequestURI()); return;
        }
        PoolDB pool = null; Connection conn = null; PreparedStatement p = null; ResultSet rs = null;
        try {
            pool = new PoolDB(); conn = pool.getConnection();
            if (!guardNotDefaultGroup(req, res, conn, groupId)) return;
            p = conn.prepareStatement(
                "INSERT INTO message_group_members (group_id, user_id) VALUES (?::uuid, ?::uuid) ON CONFLICT DO NOTHING"
            );
            p.setString(1, groupId); p.setString(2, userId);
            p.executeUpdate();
            JSONObject result = new JSONObject(); result.put("success", true);
            OutputProcessor.send(res, 200, result);
        } finally { if (pool != null) try { pool.cleanup(rs, p, conn); } catch (Exception i) {} }
    }

    @SuppressWarnings("unchecked")
    private void removeGroupMember(HttpServletRequest req, HttpServletResponse res, JSONObject input) throws Exception {
        String groupId = (String) input.get("group_id");
        String userId = (String) input.get("user_id");
        if (isBlank(groupId) || isBlank(userId)) {
            OutputProcessor.errorResponse(res, 400, "Bad Request", "group_id and user_id are required", req.getRequestURI()); return;
        }
        PoolDB pool = null; Connection conn = null; PreparedStatement p = null;
        try {
            pool = new PoolDB(); conn = pool.getConnection();
            if (!guardNotDefaultGroup(req, res, conn, groupId)) return;
            p = conn.prepareStatement("DELETE FROM message_group_members WHERE group_id = ?::uuid AND user_id = ?::uuid");
            p.setString(1, groupId); p.setString(2, userId);
            p.executeUpdate();
            JSONObject result = new JSONObject(); result.put("success", true);
            OutputProcessor.send(res, 200, result);
        } finally { if (pool != null) try { pool.cleanup(null, p, conn); } catch (Exception i) {} }
    }

    // Membership in the default ("All Group") group is automatic and global
    // (every user, forever) - admins manage membership for every other group,
    // not this one. Sends the error response itself and returns false on block.
    private boolean guardNotDefaultGroup(HttpServletRequest req, HttpServletResponse res, Connection conn, String groupId) throws Exception {
        PreparedStatement p = null; ResultSet rs = null;
        try {
            p = conn.prepareStatement("SELECT is_default FROM message_groups WHERE id = ?::uuid");
            p.setString(1, groupId);
            rs = p.executeQuery();
            if (rs.next() && rs.getBoolean(1)) {
                OutputProcessor.errorResponse(res, 400, "Bad Request", "Membership in the default group cannot be changed", req.getRequestURI());
                return false;
            }
            return true;
        } finally {
            try { if (rs != null) rs.close(); } catch (Exception ignored) {}
            try { if (p != null) p.close(); } catch (Exception ignored) {}
        }
    }
}

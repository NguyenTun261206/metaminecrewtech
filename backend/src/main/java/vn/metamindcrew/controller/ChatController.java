package vn.metamindcrew.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.Json;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.security.AuthUser;
import vn.metamindcrew.security.RateLimiter;
import vn.metamindcrew.service.*;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Chat tổng (chỉ thành viên đã đăng nhập). Giao diện hỏi tin mới mỗi vài giây (?after=id), không cần WebSocket.
 *  - Kênh chung (PUBLIC), kênh nhóm (GROUP, chỉ thành viên nhóm), tin nhắn riêng 1-1 (DM, có chặn).
 *  - #thong-bao: chỉ Admin/Leader đăng. #tro-ly-ai: hỏi riêng trợ lý AI. "@tro-ly câu hỏi" ở kênh khác: trợ lý trả lời công khai.
 *  - Trả lời trích dẫn, thả cảm xúc, @nhắc tên (gửi thông báo), bình chọn, AI tóm tắt kênh.
 */
public final class ChatController {
    static final RateLimiter SEND_LIMIT = new RateLimiter(20, 60_000L);
    static final Pattern MENTION_BOT = Pattern.compile("^\\s*@(tro-ly|trợ-lý|trợ lý|troly|bot)\\b[\\s,:]*(.*)$", Pattern.CASE_INSENSITIVE | Pattern.DOTALL | Pattern.UNICODE_CASE);
    static final List<String> EMOJI = List.of("👍", "❤️", "😂", "😮", "🎉", "🙏");

    private ChatController() {}

    public static void register(Router r) {
        r.get("/api/chat/channels", ChatController::channels);
        r.get("/api/chat/channels/{slug}/messages", ChatController::messages);
        r.post("/api/chat/channels/{slug}/messages", ctx -> { vn.metamindcrew.service.EmailVerifyService.require(ctx.requireUser(), "nhắn tin trong chat"); return send(ctx); });
        r.post("/api/chat/channels/{slug}/summary", ChatController::summary);
        r.post("/api/chat/channels/{slug}/polls", ChatController::createPoll);
        r.post("/api/chat/polls/{id}/vote", ChatController::vote);
        r.delete("/api/chat/messages/{id}", ChatController::delete);
        r.post("/api/chat/messages/{id}/react", ChatController::react);
        r.post("/api/chat/dm", ctx -> { vn.metamindcrew.service.EmailVerifyService.require(ctx.requireUser(), "nhắn tin riêng"); return openDm(ctx); });
        r.post("/api/chat/block", ChatController::block);
        r.get("/api/chat/online", ChatController::online);
    }

    static Map<String, Object> channel(String slug, AuthUser u) {
        Map<String, Object> c = Database.queryOne("SELECT id, slug, name, description, staff_only_post, is_bot, kind, group_id FROM chat_channels WHERE slug = ?", slug);
        if (c == null || !CommunityService.canAccess(u, c)) throw ApiException.notFound("kênh chat");
        return c;
    }

    static String visibleSql() {
        return " AND NOT m.hidden AND (m.for_user_id IS NULL OR m.for_user_id = ?)";
    }

    /** Kênh người dùng thấy được: kênh chung + kênh nhóm của mình + tin nhắn riêng của mình. */
    static String accessSql() {
        return "(c.kind = 'PUBLIC' OR (c.kind = 'GROUP' AND (? OR EXISTS (SELECT 1 FROM group_members gm WHERE gm.group_id = c.group_id AND gm.user_id = ?) " +
                "OR EXISTS (SELECT 1 FROM crew_groups g WHERE g.id = c.group_id AND g.leader_id = ?))) " +
                "OR (c.kind IN ('DM','STUDY') AND EXISTS (SELECT 1 FROM chat_channel_members cm WHERE cm.channel_id = c.id AND cm.user_id = ?)) " +
                "OR (c.kind = 'STAFF' AND ?))";
    }

    static Object channels(Ctx ctx) {
        CommunityService.requireActive(ctx);
        AuthUser u = ctx.user;
        CommunityService.touch(u);
        List<Map<String, Object>> list = Database.query("SELECT c.id, c.slug, c.name, c.description, c.staff_only_post, c.is_bot, c.kind, " +
                "(SELECT COUNT(*) FROM chat_messages m WHERE m.channel_id = c.id AND m.id > COALESCE(r.last_read_id, 0)" + visibleSql() +
                " AND (m.user_id IS NULL OR m.user_id <> ?)) AS unread, " +
                "(SELECT MAX(m.id) FROM chat_messages m WHERE m.channel_id = c.id AND NOT m.hidden) AS last_id, " +
                "(SELECT u2.full_name FROM chat_channel_members cm JOIN users u2 ON u2.id = cm.user_id WHERE c.kind = 'DM' AND cm.channel_id = c.id AND cm.user_id <> ? LIMIT 1) AS dm_name, " +
                "(SELECT u2.username FROM chat_channel_members cm JOIN users u2 ON u2.id = cm.user_id WHERE c.kind = 'DM' AND cm.channel_id = c.id AND cm.user_id <> ? LIMIT 1) AS dm_username " +
                "FROM chat_channels c LEFT JOIN chat_reads r ON r.channel_id = c.id AND r.user_id = ? WHERE " + accessSql() +
                " ORDER BY CASE c.kind WHEN 'PUBLIC' THEN 0 WHEN 'STAFF' THEN 1 WHEN 'GROUP' THEN 1 WHEN 'STUDY' THEN 1 ELSE 2 END, c.sort_order, last_id DESC NULLS LAST, c.id",
                u.id(), u.id(), u.id(), u.id(), u.id(), u.isAdmin(), u.id(), u.id(), u.id(), u.isStaff());
        list.removeIf(c -> "DM".equals(c.get("kind")) && c.get("lastId") == null && !Objects.equals(c.get("slug"), ctx.q("keep")));
        for (var c : list) {
            c.put("canPost", !Boolean.TRUE.equals(c.get("staffOnlyPost")) || u.isStaff());
            if ("DM".equals(c.get("kind"))) c.put("name", c.get("dmName") == null ? "Tin nhắn riêng" : c.get("dmName"));
        }
        return Map.of("channels", list,
                "online", Database.count("SELECT COUNT(*) FROM users WHERE last_seen_at > NOW() - INTERVAL '3 minutes' AND status = 'ACTIVE'"),
                "botEnabled", SettingsService.flag("ai_qa_enabled", true), "emoji", EMOJI);
    }

    static final String MSG_COLS = "m.id, m.body, m.is_bot, m.created_at, m.user_id, m.reply_to_id, m.poll_id, u.username AS author_username, u.full_name AS author_name, u.role AS author_role, " +
            "COALESCE((SELECT mm.avatar_url FROM members mm WHERE mm.user_id = u.id ORDER BY mm.id LIMIT 1), u.avatar_url) AS author_avatar";

    static List<Map<String, Object>> shape(List<Map<String, Object>> rows, AuthUser me) {
        if (rows.isEmpty()) return rows;
        List<Long> ids = new ArrayList<>();
        for (var m : rows) ids.add(((Number) m.get("id")).longValue());
        String in = String.join(",", Collections.nCopies(ids.size(), "?"));
        // Cảm xúc
        Map<Long, List<Map<String, Object>>> reacts = new HashMap<>();
        for (var r : Database.query("SELECT message_id, emoji, COUNT(*) AS n, BOOL_OR(user_id = ?) AS mine FROM chat_reactions WHERE message_id IN (" + in + ") GROUP BY message_id, emoji ORDER BY MIN(created_at)",
                prepend(me.id(), ids))) {
            reacts.computeIfAbsent(((Number) r.get("messageId")).longValue(), k -> new ArrayList<>()).add(Map.of("emoji", r.get("emoji"), "n", r.get("n"), "mine", r.get("mine")));
        }
        for (var m : rows) {
            boolean bot = Boolean.TRUE.equals(m.get("isBot"));
            if (bot) m.put("authorName", "Trợ lý AI");
            m.put("authorBadge", bot ? "Bot" : CommunityService.roleLabel(m.get("authorRole")));
            m.put("mine", !bot && m.get("userId") != null && ((Number) m.get("userId")).longValue() == me.id());
            m.remove("authorRole");
            m.put("reactions", reacts.getOrDefault(((Number) m.get("id")).longValue(), List.of()));
            if (m.get("replyToId") != null) {
                Map<String, Object> q = Database.queryOne("SELECT m.id, m.body, m.hidden, m.is_bot, u.full_name AS name FROM chat_messages m LEFT JOIN users u ON u.id = m.user_id WHERE m.id = ?", m.get("replyToId"));
                if (q != null) m.put("replyTo", Map.of("id", q.get("id"), "name", Boolean.TRUE.equals(q.get("isBot")) ? "Trợ lý AI" : Objects.toString(q.get("name"), ""),
                        "body", Boolean.TRUE.equals(q.get("hidden")) ? "(tin đã ẩn)" : NotificationService.snippet((String) q.get("body"), 120)));
            }
            if (m.get("pollId") != null) m.put("poll", pollJson(((Number) m.get("pollId")).longValue(), me));
        }
        return rows;
    }

    static Object[] prepend(Object first, List<Long> rest) {
        Object[] out = new Object[rest.size() + 1];
        out[0] = first;
        for (int i = 0; i < rest.size(); i++) out[i + 1] = rest.get(i);
        return out;
    }

    static Object messages(Ctx ctx) {
        CommunityService.requireActive(ctx);
        AuthUser u = ctx.user;
        Map<String, Object> c = channel(ctx.pathParams.get("slug"), u);
        long cid = ((Number) c.get("id")).longValue();
        long after = Long.parseLong(Optional.ofNullable(ctx.q("after")).filter(s -> s.matches("\\d{1,18}")).orElse("0"));
        long before = Long.parseLong(Optional.ofNullable(ctx.q("before")).filter(s -> s.matches("\\d{1,18}")).orElse("0"));
        int limit = ctx.qInt("limit", 40, 1, 100);
        List<Map<String, Object>> rows;
        if (after > 0) {
            rows = Database.query("SELECT " + MSG_COLS + " FROM chat_messages m LEFT JOIN users u ON u.id = m.user_id WHERE m.channel_id = ? AND m.id > ?" +
                    visibleSql() + " ORDER BY m.id LIMIT ?", cid, after, u.id(), limit);
        } else {
            String extra = before > 0 ? " AND m.id < " + before : "";
            rows = Database.query("SELECT * FROM (SELECT " + MSG_COLS + " FROM chat_messages m LEFT JOIN users u ON u.id = m.user_id WHERE m.channel_id = ?" + extra +
                    visibleSql() + " ORDER BY m.id DESC LIMIT ?) t ORDER BY id", cid, u.id(), limit);
        }
        shape(rows, u);
        if (!rows.isEmpty()) {
            Object last = rows.get(rows.size() - 1).get("id");
            Database.update("INSERT INTO chat_reads(user_id, channel_id, last_read_id) VALUES (?,?,?) ON CONFLICT (user_id, channel_id) " +
                    "DO UPDATE SET last_read_id = GREATEST(chat_reads.last_read_id, EXCLUDED.last_read_id)", u.id(), cid, last);
        }
        CommunityService.touch(u);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("messages", rows);
        out.put("hasMore", after == 0 && rows.size() == limit);
        out.put("canModerate", u.isStaff() && !"DM".equals(c.get("kind")));
        if ("DM".equals(c.get("kind"))) {
            Map<String, Object> other = Database.queryOne("SELECT u.id, u.username, u.full_name, " +
                    "EXISTS (SELECT 1 FROM user_blocks b WHERE b.user_id = ? AND b.blocked_id = u.id) AS blocked_by_me " +
                    "FROM chat_channel_members cm JOIN users u ON u.id = cm.user_id WHERE cm.channel_id = ? AND cm.user_id <> ? LIMIT 1", u.id(), cid, u.id());
            out.put("dmWith", other);
        }
        return out;
    }

    static Map<String, Object> insert(long channelId, Long userId, String body, boolean bot, Long forUser, Long replyTo, Long pollId) {
        long id = Database.insert("INSERT INTO chat_messages(channel_id, user_id, body, is_bot, for_user_id, reply_to_id, poll_id) VALUES (?,?,?,?,?,?,?)",
                channelId, userId, body, bot, forUser, replyTo, pollId);
        if (forUser == null) vn.metamindcrew.service.LiveBus.chat(channelId, id);
        else vn.metamindcrew.service.LiveBus.chatFor(forUser, channelId, id);
        return Database.queryOne("SELECT " + MSG_COLS + " FROM chat_messages m LEFT JOIN users u ON u.id = m.user_id WHERE m.id = ?", id);
    }

    static String askBot(String question, AuthUser u) { return askBot(question, u, null); }

    /** Kênh #tro-ly-ai: gửi kèm vài lượt hỏi đáp trước của chính người này để trợ lý hiểu câu hỏi nối tiếp. */
    static String askBot(String question, AuthUser u, Long channelId) {
        try {
            com.fasterxml.jackson.databind.node.ArrayNode hist = vn.metamindcrew.http.Json.M.createArrayNode();
            if (channelId != null) {
                List<Map<String, Object>> prev = Database.query("SELECT body, is_bot FROM chat_messages WHERE channel_id = ? AND (user_id = ? OR for_user_id = ?) ORDER BY id DESC LIMIT 7", channelId, u.id(), u.id());
                Collections.reverse(prev);
                if (!prev.isEmpty()) prev.remove(prev.size() - 1);   // bỏ chính câu vừa hỏi
                for (var m : prev) hist.addObject().put("role", Boolean.TRUE.equals(m.get("isBot")) ? "assistant" : "user").put("text", String.valueOf(m.get("body")));
            }
            ObjectNode r = vn.metamindcrew.service.AssistantService.ask(question, hist, u, false);
            return r.path("answer").asText("Trợ lý chưa trả lời được câu này.");
        } catch (ApiException e) {
            return "Trợ lý chưa trả lời được: " + e.getMessage();
        } catch (Exception e) {
            return "Trợ lý đang bận, bạn thử lại sau ít phút nhé.";
        }
    }

    static String channelLink(Map<String, Object> c) { return "chat.html#" + c.get("slug"); }

    static String channelLabel(Map<String, Object> c) {
        return "DM".equals(c.get("kind")) ? "tin nhắn riêng" : "#" + c.get("name");
    }

    static void checkDmBlocked(Map<String, Object> c, AuthUser u) {
        if (!"DM".equals(c.get("kind"))) return;
        if (Database.count("SELECT COUNT(*) FROM chat_channel_members cm JOIN user_blocks b ON (b.user_id = cm.user_id AND b.blocked_id = ?) OR (b.user_id = ? AND b.blocked_id = cm.user_id) " +
                "WHERE cm.channel_id = ? AND cm.user_id <> ?", u.id(), u.id(), c.get("id"), u.id()) > 0)
            throw new ApiException(403, "Không gửi được: một trong hai người đã chặn tin nhắn riêng");
    }

    static Object send(Ctx ctx) {
        CommunityService.requireActive(ctx);
        CommunityService.requireCanPost(ctx.user);
        AuthUser u = ctx.user;
        Map<String, Object> c = channel(ctx.pathParams.get("slug"), u);
        if (Boolean.TRUE.equals(c.get("staffOnlyPost")) && !u.isStaff()) throw ApiException.forbidden();
        checkDmBlocked(c, u);
        SEND_LIMIT.check("chat:" + u.id(), "Bạn gửi tin quá nhanh, vui lòng chờ vài giây");
        JsonNode b = ctx.body();
        String body = b.path("body").asText("").trim();
        if (body.isEmpty()) throw ApiException.badRequest("Tin nhắn trống");
        if (body.length() > 2000) throw ApiException.badRequest("Tin nhắn tối đa 2.000 ký tự");
        if (!u.isStaff() && AiAssist.bad(body)) throw ApiException.badRequest("Tin nhắn có từ ngữ không phù hợp, bạn sửa lại giúp nhé");
        long cid = ((Number) c.get("id")).longValue();
        Long replyTo = b.hasNonNull("replyToId") ? b.path("replyToId").asLong() : null;
        if (replyTo != null && Database.count("SELECT COUNT(*) FROM chat_messages WHERE id = ? AND channel_id = ?", replyTo, cid) == 0) replyTo = null;
        boolean botChannel = Boolean.TRUE.equals(c.get("isBot"));
        List<Map<String, Object>> created = new ArrayList<>();
        created.add(insert(cid, u.id(), body, false, botChannel ? u.id() : null, replyTo, null));
        CommunityService.touch(u);
        long myId = ((Number) created.get(0).get("id")).longValue();
        if (botChannel) {
            created.add(insert(cid, null, askBot(body, u, cid), true, u.id(), myId, null));
            return Map.of("messages", shape(created, u));
        }
        // Thông báo: người được @nhắc, người bị trả lời, người nhận tin riêng
        String link = channelLink(c), where = channelLabel(c);
        Set<Long> notified = new HashSet<>();
        for (Long id : NotificationService.mentioned(body)) {
            Map<String, Object> target = Database.queryOne("SELECT id FROM users WHERE id = ?", id);
            if (target == null) continue;
            Map<String, Object> tr = Database.queryOne("SELECT role FROM users WHERE id = ?", id);
            if (!CommunityService.canAccess(new AuthUser(id, "", "", tr == null ? "MEMBER" : String.valueOf(tr.get("role"))), c) && !"PUBLIC".equals(c.get("kind"))) continue;
            NotificationService.notify(id, "MENTION", u.fullName() + " nhắc đến bạn ở " + where, NotificationService.snippet(body, 140), link, u.id());
            notified.add(id);
        }
        if (replyTo != null) {
            Map<String, Object> q = Database.queryOne("SELECT user_id FROM chat_messages WHERE id = ?", replyTo);
            if (q != null && q.get("userId") != null && notified.add(((Number) q.get("userId")).longValue()))
                NotificationService.notify(((Number) q.get("userId")).longValue(), "REPLY", u.fullName() + " trả lời tin nhắn của bạn ở " + where, NotificationService.snippet(body, 140), link, u.id());
        }
        if ("DM".equals(c.get("kind"))) {
            for (Long id : CommunityService.channelMembers(c)) {
                if (id == u.id() || notified.contains(id)) continue;
                // Không dồn thông báo: chỉ báo khi chưa có thông báo tin riêng chưa đọc từ người này
                if (Database.count("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND type = 'DM' AND actor_id = ? AND read_at IS NULL", id, u.id()) == 0)
                    NotificationService.notify(id, "DM", u.fullName() + " nhắn tin riêng cho bạn", NotificationService.snippet(body, 140), link, u.id());
            }
        }
        Matcher m = MENTION_BOT.matcher(body);
        if (m.matches() && SettingsService.flag("chat_bot_mentions", true)) {
            String q = m.group(2).trim();
            created.add(insert(cid, null, q.isEmpty() ? "Bạn muốn hỏi gì về Meta-mind-crew? Gõ \"@tro-ly\" kèm câu hỏi nhé." : askBot(q, u), true, null, myId, null));
        }
        return Map.of("messages", shape(created, u));
    }

    static Object summary(Ctx ctx) {
        CommunityService.requireActive(ctx);
        Map<String, Object> c = channel(ctx.pathParams.get("slug"), ctx.user);
        if (Boolean.TRUE.equals(c.get("isBot"))) throw ApiException.badRequest("Kênh trợ lý không cần tóm tắt");
        return AiAssist.summarizeChannel(((Number) c.get("id")).longValue(), ctx.user);
    }

    // ---------------- Cảm xúc ----------------

    static Object react(Ctx ctx) {
        CommunityService.requireActive(ctx);
        AuthUser u = ctx.user;
        long id = ctx.idParam();
        Map<String, Object> m = Database.queryOne("SELECT m.channel_id, m.hidden, m.for_user_id FROM chat_messages m WHERE m.id = ?", id);
        if (m == null || Boolean.TRUE.equals(m.get("hidden"))) throw ApiException.notFound("tin nhắn");
        Map<String, Object> c = Database.queryOne("SELECT id, kind, group_id FROM chat_channels WHERE id = ?", m.get("channelId"));
        if (!CommunityService.canAccess(u, c) || (m.get("forUserId") != null && ((Number) m.get("forUserId")).longValue() != u.id())) throw ApiException.notFound("tin nhắn");
        String emoji = ctx.body().path("emoji").asText("");
        if (!EMOJI.contains(emoji)) throw ApiException.badRequest("Cảm xúc không hợp lệ");
        int removed = Database.update("DELETE FROM chat_reactions WHERE message_id = ? AND user_id = ? AND emoji = ?", id, u.id(), emoji);
        if (removed == 0) Database.update("INSERT INTO chat_reactions(message_id, user_id, emoji) VALUES (?,?,?) ON CONFLICT DO NOTHING", id, u.id(), emoji);
        List<Map<String, Object>> list = new ArrayList<>();
        for (var r : Database.query("SELECT emoji, COUNT(*) AS n, BOOL_OR(user_id = ?) AS mine FROM chat_reactions WHERE message_id = ? GROUP BY emoji ORDER BY MIN(created_at)", u.id(), id))
            list.add(Map.of("emoji", r.get("emoji"), "n", r.get("n"), "mine", r.get("mine")));
        return Map.of("reactions", list);
    }

    // ---------------- Bình chọn ----------------

    static Map<String, Object> pollJson(long pollId, AuthUser me) {
        Map<String, Object> p = Database.queryOne("SELECT id, question, options, multi, closes_at, closes_at IS NOT NULL AND closes_at < NOW() AS closed, created_by FROM polls WHERE id = ?", pollId);
        if (p == null) return null;
        JsonNode opts = (JsonNode) p.get("options");
        long[] counts = new long[opts.size()];
        Set<Integer> mine = new HashSet<>();
        for (var v : Database.query("SELECT option_idx, user_id FROM poll_votes WHERE poll_id = ?", pollId)) {
            int i = ((Number) v.get("optionIdx")).intValue();
            if (i >= 0 && i < counts.length) counts[i]++;
            if (((Number) v.get("userId")).longValue() == me.id()) mine.add(i);
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < opts.size(); i++) out.add(Map.of("label", opts.get(i).asText(), "votes", counts[i], "mine", mine.contains(i)));
        long voters = Database.count("SELECT COUNT(DISTINCT user_id) FROM poll_votes WHERE poll_id = ?", pollId);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("id", p.get("id"));
        r.put("question", p.get("question"));
        r.put("multi", p.get("multi"));
        r.put("closesAt", p.get("closesAt"));
        r.put("closed", p.get("closed"));
        r.put("voters", voters);
        r.put("options", out);
        r.put("canClose", p.get("createdBy") != null && ((Number) p.get("createdBy")).longValue() == me.id());
        return r;
    }

    static Object createPoll(Ctx ctx) {
        CommunityService.requireActive(ctx);
        CommunityService.requireCanPost(ctx.user);
        AuthUser u = ctx.user;
        Map<String, Object> c = channel(ctx.pathParams.get("slug"), u);
        if (Boolean.TRUE.equals(c.get("isBot")) || "DM".equals(c.get("kind"))) throw ApiException.badRequest("Không tạo bình chọn ở kênh này");
        if (Boolean.TRUE.equals(c.get("staffOnlyPost")) && !u.isStaff()) throw ApiException.forbidden();
        if ("PUBLIC".equals(c.get("kind")) && !u.isStaff()) throw new ApiException(403, "Ở kênh chung chỉ Admin, Leader tạo bình chọn. Bạn tạo được trong kênh nhóm của mình.");
        JsonNode b = ctx.body();
        String q = b.path("question").asText("").trim();
        if (q.length() < 3 || q.length() > 300) throw ApiException.badRequest("Câu hỏi bình chọn 3–300 ký tự");
        List<String> opts = new ArrayList<>();
        b.path("options").forEach(o -> { String t = o.asText("").trim(); if (!t.isEmpty() && !opts.contains(t)) opts.add(NotificationService.snippet(t, 100)); });
        if (opts.size() < 2 || opts.size() > 8) throw ApiException.badRequest("Cần từ 2 đến 8 lựa chọn khác nhau");
        int hours = b.path("closesInHours").asInt(0);
        if (hours < 0 || hours > 24 * 30) throw ApiException.badRequest("Thời hạn tối đa 30 ngày");
        long cid = ((Number) c.get("id")).longValue();
        long pid = Database.insert("INSERT INTO polls(channel_id, question, options, multi, closes_at, created_by) VALUES (?,?,?::jsonb,?, " +
                (hours > 0 ? "NOW() + make_interval(hours => " + hours + ")" : "NULL") + ", ?)", cid, q, Json.write(opts), b.path("multi").asBoolean(false), u.id());
        Map<String, Object> msg = insert(cid, u.id(), "📊 Bình chọn: " + q, false, null, null, pid);
        NotificationService.notifyMany(CommunityService.channelMembers(c), "POLL", u.fullName() + " tạo bình chọn ở " + channelLabel(c), q, channelLink(c), u.id());
        return Map.of("messages", shape(new ArrayList<>(List.of(msg)), u));
    }

    static Object vote(Ctx ctx) {
        CommunityService.requireActive(ctx);
        AuthUser u = ctx.user;
        long id = ctx.idParam();
        Map<String, Object> p = Database.queryOne("SELECT p.channel_id, p.options, p.multi, p.closes_at IS NOT NULL AND p.closes_at < NOW() AS closed FROM polls p WHERE p.id = ?", id);
        if (p == null) throw ApiException.notFound("bình chọn");
        Map<String, Object> c = Database.queryOne("SELECT id, kind, group_id FROM chat_channels WHERE id = ?", p.get("channelId"));
        if (!CommunityService.canAccess(u, c)) throw ApiException.notFound("bình chọn");
        JsonNode b = ctx.body();
        if (b.path("close").asBoolean(false)) {
            if (Database.update("UPDATE polls SET closes_at = NOW() WHERE id = ? AND created_by = ?", id, u.id()) == 0 && !u.isStaff()) throw ApiException.forbidden();
            if (u.isStaff()) Database.update("UPDATE polls SET closes_at = NOW() WHERE id = ?", id);
            return Map.of("poll", pollJson(id, u));
        }
        if (Boolean.TRUE.equals(p.get("closed"))) throw ApiException.badRequest("Bình chọn đã đóng");
        int n = ((JsonNode) p.get("options")).size();
        List<Integer> picks = new ArrayList<>();
        b.path("options").forEach(o -> { int i = o.asInt(-1); if (i >= 0 && i < n && !picks.contains(i)) picks.add(i); });
        if (!Boolean.TRUE.equals(p.get("multi")) && picks.size() > 1) throw ApiException.badRequest("Bình chọn này chỉ chọn một");
        Database.tx(() -> {
            Database.update("DELETE FROM poll_votes WHERE poll_id = ? AND user_id = ?", id, u.id());
            for (int i : picks) Database.update("INSERT INTO poll_votes(poll_id, user_id, option_idx) VALUES (?,?,?)", id, u.id(), i);
            return null;
        });
        return Map.of("poll", pollJson(id, u));
    }

    // ---------------- Tin nhắn riêng ----------------

    static Object openDm(Ctx ctx) {
        CommunityService.requireActive(ctx);
        AuthUser u = ctx.user;
        JsonNode b = ctx.body();
        Map<String, Object> other = b.hasNonNull("userId")
                ? Database.queryOne("SELECT id, full_name FROM users WHERE id = ? AND status = 'ACTIVE'", b.path("userId").asLong())
                : Database.queryOne("SELECT id, full_name FROM users WHERE username = ? AND status = 'ACTIVE'", b.path("username").asText("").toLowerCase(Locale.ROOT));
        if (other == null) throw ApiException.notFound("thành viên");
        long oid = ((Number) other.get("id")).longValue();
        if (oid == u.id()) throw ApiException.badRequest("Không nhắn tin riêng cho chính mình");
        if (Database.count("SELECT COUNT(*) FROM user_blocks WHERE user_id = ? AND blocked_id = ?", oid, u.id()) > 0)
            throw new ApiException(403, "Thành viên này không nhận tin nhắn riêng từ bạn");
        long a = Math.min(u.id(), oid), bId = Math.max(u.id(), oid);
        String slug = "dm-" + a + "-" + bId;
        Database.update("INSERT INTO chat_channels(slug, name, description, kind, sort_order) VALUES (?, 'Tin nhắn riêng', 'Chỉ hai người thấy', 'DM', 90) ON CONFLICT (slug) DO NOTHING", slug);
        Map<String, Object> c = Database.queryOne("SELECT id FROM chat_channels WHERE slug = ?", slug);
        Database.update("INSERT INTO chat_channel_members(channel_id, user_id) VALUES (?,?), (?,?) ON CONFLICT DO NOTHING", c.get("id"), u.id(), c.get("id"), oid);
        return Map.of("slug", slug, "name", other.get("fullName"));
    }

    static Object block(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        JsonNode b = ctx.body();
        long oid = b.path("userId").asLong(0);
        if (oid == u.id() || Database.count("SELECT COUNT(*) FROM users WHERE id = ?", oid) == 0) throw ApiException.badRequest("Thành viên không hợp lệ");
        boolean blocked = b.path("blocked").asBoolean(true);
        if (blocked) Database.update("INSERT INTO user_blocks(user_id, blocked_id) VALUES (?,?) ON CONFLICT DO NOTHING", u.id(), oid);
        else Database.update("DELETE FROM user_blocks WHERE user_id = ? AND blocked_id = ?", u.id(), oid);
        return Map.of("blocked", blocked);
    }

    static Object delete(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        long id = ctx.idParam();
        Map<String, Object> m = Database.queryOne("SELECT m.user_id, m.for_user_id, c.kind FROM chat_messages m JOIN chat_channels c ON c.id = m.channel_id WHERE m.id = ?", id);
        if (m == null) throw ApiException.notFound("tin nhắn");
        Long owner = m.get("userId") == null ? null : ((Number) m.get("userId")).longValue();
        Long forUser = m.get("forUserId") == null ? null : ((Number) m.get("forUserId")).longValue();
        if ((owner != null && owner == u.id()) || (forUser != null && forUser == u.id())) {
            Database.update("UPDATE chat_messages SET hidden = TRUE WHERE id = ?", id);
        } else {
            if ("DM".equals(m.get("kind"))) throw ApiException.forbidden();
            if (owner == null ? !u.isStaff() : !CommunityService.inScope(u, owner)) throw ApiException.forbidden();
            Database.update("UPDATE chat_messages SET hidden = TRUE WHERE id = ?", id);
            AuditService.action(ctx, "CHAT_HIDE", "MESSAGE", id, "Ẩn tin nhắn chat #" + id);
        }
        Database.update("UPDATE content_reports SET status = 'RESOLVED', handled_by = ?, handled_at = NOW() WHERE target_type = 'MESSAGE' AND target_id = ? AND status = 'OPEN'", u.id(), id);
        return Map.of("ok", true);
    }

    static Object online(Ctx ctx) {
        CommunityService.requireActive(ctx);
        List<Map<String, Object>> users = Database.query("SELECT u.id, u.username, u.full_name AS name, u.role, " + CommunityService.AVATAR_SQL + " AS avatar " +
                "FROM users u WHERE u.last_seen_at > NOW() - INTERVAL '3 minutes' AND u.status = 'ACTIVE' ORDER BY u.role, u.full_name LIMIT 40");
        for (var x : users) x.put("badge", CommunityService.roleLabel(x.remove("role")));
        return Map.of("users", users);
    }
}

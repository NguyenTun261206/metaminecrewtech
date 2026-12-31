package vn.metamindcrew.controller;

import com.fasterxml.jackson.databind.JsonNode;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.security.AuthUser;
import vn.metamindcrew.security.RateLimiter;
import vn.metamindcrew.service.AiAssist;
import vn.metamindcrew.service.AuditService;
import vn.metamindcrew.service.CommunityService;
import vn.metamindcrew.service.NotificationService;

import java.util.*;

/**
 * Bảng tin cộng đồng: thành viên chia sẻ kinh nghiệm, hỏi đáp, tìm đồng đội, cơ hội.
 *  - Khách xem bài đã đăng; đăng bài, bình luận, "Hữu ích", lưu, báo cáo cần đăng nhập.
 *  - Bài của thành viên mới (dưới N ngày) chờ Leader duyệt; bài bị báo cáo đủ ngưỡng tự ẩn.
 */
public final class CommunityController {
    static final RateLimiter POST_LIMIT = new RateLimiter(6, 10 * 60_000L);
    static final RateLimiter COMMENT_LIMIT = new RateLimiter(20, 5 * 60_000L);
    static final RateLimiter REPORT_LIMIT = new RateLimiter(20, 60 * 60_000L);

    private CommunityController() {}

    public static void register(Router r) {
        r.get("/api/community/posts", CommunityController::list);
        r.get("/api/community/posts/{id}", CommunityController::detail);
        r.post("/api/community/posts", ctx -> { vn.metamindcrew.service.EmailVerifyService.require(ctx.requireUser(), "đăng bài"); return create(ctx); });
        r.put("/api/community/posts/{id}", CommunityController::update);
        r.delete("/api/community/posts/{id}", CommunityController::delete);
        r.post("/api/community/posts/{id}/like", CommunityController::like);
        r.post("/api/community/posts/{id}/save", CommunityController::save);
        r.post("/api/community/posts/{id}/comments", ctx -> { vn.metamindcrew.service.EmailVerifyService.require(ctx.requireUser(), "bình luận"); return comment(ctx); });
        r.delete("/api/community/comments/{id}", CommunityController::deleteComment);
        r.post("/api/community/report", CommunityController::report);
        r.get("/api/community/sidebar", CommunityController::sidebar);
        r.get("/api/public/community/highlights", CommunityController::highlights);
        r.post("/api/community/posts/{id}/solve", CommunityController::solve);
        r.get("/api/community/users/{username}", CommunityController::profile);
        r.get("/api/community/mention", CommunityController::mentionSearch);
        r.post("/api/community/comments/{id}/vote", CommunityController::vote);
        r.get("/api/community/tags", CommunityController::popularTags);
    }

    static final String POST_COLS = "p.id, p.tag, p.tags, p.title, p.body, p.image_url, p.status, p.review_note, p.pinned, p.created_at, p.updated_at, " +
            "p.author_id, p.solved_comment_id, u.full_name AS author_name, u.username AS author_username, u.role AS author_role, " + CommunityService.AVATAR_SQL + " AS author_avatar, " +
            "(SELECT COUNT(*) FROM community_reactions x WHERE x.post_id = p.id) AS likes, " +
            "(SELECT COUNT(*) FROM community_comments c WHERE c.post_id = p.id AND NOT c.hidden) AS comments";

    static Map<String, Object> shape(Map<String, Object> p, AuthUser me, Set<Long> liked, Set<Long> saved) {
        long id = ((Number) p.get("id")).longValue();
        p.put("tagLabel", CommunityService.TAGS.get(String.valueOf(p.get("tag"))));
        p.put("authorBadge", CommunityService.roleLabel(p.get("authorRole")));
        p.put("liked", liked.contains(id));
        p.put("saved", saved.contains(id));
        p.put("mine", me != null && me.id() == ((Number) p.get("authorId")).longValue());
        return p;
    }

    static Set<Long> ids(String sql, Object... args) {
        Set<Long> out = new HashSet<>();
        for (var r : Database.query(sql, args)) out.add(((Number) r.values().iterator().next()).longValue());
        return out;
    }

    static Object list(Ctx ctx) {
        AuthUser me = ctx.user;
        List<Object> args = new ArrayList<>();
        StringBuilder where = new StringBuilder();
        String view = ctx.q("view");
        if ("mine".equals(view)) {
            me = ctx.requireUser();
            where.append(" AND p.author_id = ?");
            args.add(me.id());
        } else if ("following".equals(view)) {
            me = ctx.requireUser();
            where.append(" AND p.status = 'PUBLISHED' AND EXISTS (SELECT 1 FROM follows f WHERE f.user_id = ? AND f.target_type = 'USER' AND f.target_id = p.author_id)");
            args.add(me.id());
        } else if ("saved".equals(view)) {
            me = ctx.requireUser();
            where.append(" AND p.status = 'PUBLISHED' AND EXISTS (SELECT 1 FROM community_saves s WHERE s.post_id = p.id AND s.user_id = ?)");
            args.add(me.id());
        } else {
            where.append(" AND p.status = 'PUBLISHED'");
        }
        String tag = ctx.q("tag");
        if (tag != null && !tag.isBlank() && !"ALL".equalsIgnoreCase(tag)) {
            where.append(" AND p.tag = ?");
            args.add(CommunityService.tag(tag));
        }
        String ht = ctx.q("t");
        if (ht != null && !ht.isBlank()) {
            where.append(" AND (',' || LOWER(COALESCE(p.tags, '')) || ',') LIKE ?");
            args.add("%," + ht.trim().toLowerCase(Locale.ROOT).replace("%", "") + ",%");
        }
        if ("1".equals(ctx.q("unsolved"))) where.append(" AND p.tag = 'HOI_DAP' AND p.solved_comment_id IS NULL");
        String author = ctx.q("author");
        if (author != null && !author.isBlank()) {
            where.append(" AND p.author_id = (SELECT id FROM users WHERE username = ?)");
            args.add(author.trim().toLowerCase(Locale.ROOT));
        }
        String q = ctx.q("q");
        if (q != null && !q.isBlank()) {
            where.append(" AND (p.title ILIKE ? OR p.body ILIKE ?)");
            String like = "%" + q.trim().replace("%", "\\%").replace("_", "\\_") + "%";
            args.add(like);
            args.add(like);
        }
        int limit = ctx.qInt("limit", 10, 1, 30);
        int page = ctx.qInt("page", 1, 1, 1000);
        long total = Database.count("SELECT COUNT(*) FROM community_posts p WHERE TRUE" + where, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(limit);
        pageArgs.add((page - 1) * limit);
        List<Map<String, Object>> rows = Database.query("SELECT " + POST_COLS + " FROM community_posts p JOIN users u ON u.id = p.author_id WHERE TRUE" + where +
                " ORDER BY p.pinned DESC, p.created_at DESC LIMIT ? OFFSET ?", pageArgs.toArray());
        Set<Long> liked = me == null ? Set.of() : ids("SELECT post_id FROM community_reactions WHERE user_id = ?", me.id());
        Set<Long> saved = me == null ? Set.of() : ids("SELECT post_id FROM community_saves WHERE user_id = ?", me.id());
        for (var p : rows) shape(p, me, liked, saved);
        if (me != null) CommunityService.touch(me);
        return Map.of("posts", rows, "total", total, "page", page, "pages", Math.max(1, (total + limit - 1) / limit),
                "tags", CommunityService.TAGS);
    }

    static Map<String, Object> loadPost(long id) {
        Map<String, Object> p = Database.queryOne("SELECT " + POST_COLS + " FROM community_posts p JOIN users u ON u.id = p.author_id WHERE p.id = ?", id);
        if (p == null) throw ApiException.notFound("bài viết");
        return p;
    }

    static Object detail(Ctx ctx) {
        AuthUser me = ctx.user;
        Map<String, Object> p = loadPost(ctx.idParam());
        long author = ((Number) p.get("authorId")).longValue();
        boolean visible = "PUBLISHED".equals(p.get("status")) || (me != null && (me.id() == author || CommunityService.inScope(me, author)));
        if (!visible) throw ApiException.notFound("bài viết");
        long id = ((Number) p.get("id")).longValue();
        Set<Long> liked = me == null ? Set.of() : ids("SELECT post_id FROM community_reactions WHERE user_id = ? AND post_id = ?", me.id(), id);
        Set<Long> saved = me == null ? Set.of() : ids("SELECT post_id FROM community_saves WHERE user_id = ? AND post_id = ?", me.id(), id);
        shape(p, me, liked, saved);
        boolean qa = "HOI_DAP".equals(p.get("tag"));
        List<Map<String, Object>> comments = Database.query("SELECT * FROM (SELECT c.id, c.body, c.created_at, c.author_id, c.is_bot, u.full_name AS author_name, u.username AS author_username, u.role AS author_role, " +
                CommunityService.AVATAR_SQL + " AS author_avatar, (SELECT COALESCE(SUM(v.value), 0) FROM comment_votes v WHERE v.comment_id = c.id) AS score, " +
                "(SELECT v.value FROM comment_votes v WHERE v.comment_id = c.id AND v.user_id = ?) AS my_vote " +
                "FROM community_comments c LEFT JOIN users u ON u.id = c.author_id WHERE c.post_id = ? AND NOT c.hidden) x " +
                "ORDER BY (x.id = ?) DESC, CASE WHEN ? THEN x.score ELSE 0 END DESC, x.id LIMIT 200",
                me == null ? 0L : me.id(), id, p.get("solvedCommentId") == null ? 0L : p.get("solvedCommentId"), qa);
        for (var c : comments) {
            boolean bot = Boolean.TRUE.equals(c.get("isBot"));
            if (bot) c.put("authorName", "Trợ lý AI");
            c.put("authorBadge", bot ? "Gợi ý của AI" : CommunityService.roleLabel(c.get("authorRole")));
            c.put("mine", me != null && c.get("authorId") != null && me.id() == ((Number) c.get("authorId")).longValue());
            c.put("solved", c.get("id").equals(p.get("solvedCommentId")));
        }
        p.put("canVote", me != null);
        p.put("canSolve", me != null && "HOI_DAP".equals(p.get("tag")) && (me.id() == author || CommunityService.inScope(me, author)));
        p.put("commentList", comments);
        p.put("canModerate", me != null && CommunityService.inScope(me, author) && me.id() != author);
        return p;
    }

    static String[] readPost(Ctx ctx) {
        JsonNode b = ctx.body();
        String tag = CommunityService.tag(b.path("tag").asText(""));
        String title = b.path("title").asText("").trim();
        String body = b.path("body").asText("").trim();
        String img = b.path("imageUrl").asText("").trim();
        if (title.length() < 5) throw ApiException.badRequest("Tiêu đề cần ít nhất 5 ký tự");
        if (title.length() > 160) throw ApiException.badRequest("Tiêu đề tối đa 160 ký tự");
        if (body.length() < 10) throw ApiException.badRequest("Nội dung cần ít nhất 10 ký tự");
        if (body.length() > 10_000) throw ApiException.badRequest("Nội dung tối đa 10.000 ký tự");
        if (!img.isEmpty() && !img.matches("^/api/media/\\d+$")) throw ApiException.badRequest("Ảnh không hợp lệ");
        return new String[]{tag, title, body, img.isEmpty() ? null : img};
    }

    /** Thẻ chủ đề: tối đa 5 thẻ, chữ thường, không dấu cách (vd python, sql, hoc-bong). */
    static void saveTags(long postId, Ctx ctx) {
        JsonNode t = ctx.body().get("tags");
        if (t == null) return;
        List<String> raw = new ArrayList<>();
        if (t.isArray()) t.forEach(x -> raw.add(x.asText("")));
        else raw.addAll(Arrays.asList(t.asText("").split("[,#\\s]+")));
        LinkedHashSet<String> tags = new LinkedHashSet<>();
        for (String x : raw) {
            String s = x.trim().toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}-]", "");
            if (s.length() >= 2 && s.length() <= 24) tags.add(s);
            if (tags.size() >= 5) break;
        }
        Database.update("UPDATE community_posts SET tags = ? WHERE id = ?", tags.isEmpty() ? null : String.join(",", tags), postId);
    }

    /** Bình chọn câu trả lời: +1 / -1 / 0 (bỏ). Không tự bình chọn bình luận của mình. */
    static Object vote(Ctx ctx) {
        CommunityService.requireActive(ctx);
        AuthUser u = ctx.user;
        long id = ctx.idParam();
        int v = ctx.body().path("value").asInt(0);
        if (v < -1 || v > 1) throw ApiException.badRequest("Giá trị bình chọn không hợp lệ");
        Map<String, Object> c = Database.queryOne("SELECT c.author_id FROM community_comments c JOIN community_posts p ON p.id = c.post_id WHERE c.id = ? AND NOT c.hidden AND p.status = 'PUBLISHED'", id);
        if (c == null) throw ApiException.notFound("bình luận");
        if (c.get("authorId") != null && ((Number) c.get("authorId")).longValue() == u.id()) throw ApiException.badRequest("Bạn không thể bình chọn câu trả lời của chính mình");
        if (v == 0) Database.update("DELETE FROM comment_votes WHERE comment_id = ? AND user_id = ?", id, u.id());
        else Database.update("INSERT INTO comment_votes(comment_id, user_id, value) VALUES (?,?,?) ON CONFLICT (comment_id, user_id) DO UPDATE SET value = EXCLUDED.value", id, u.id(), v);
        return Map.of("ok", true, "score", Database.count("SELECT COALESCE(SUM(value), 0) FROM comment_votes WHERE comment_id = ?", id), "myVote", v);
    }

    static Object popularTags(Ctx ctx) {
        return Map.of("tags", Database.query("SELECT t AS tag, COUNT(*) AS n FROM community_posts p, LATERAL unnest(string_to_array(p.tags, ',')) t " +
                "WHERE p.status = 'PUBLISHED' AND p.tags IS NOT NULL GROUP BY t ORDER BY n DESC, t LIMIT 20"));
    }

    static Object create(Ctx ctx) {
        CommunityService.requireActive(ctx);
        CommunityService.requireCanPost(ctx.user);
        AuthUser u = ctx.user;
        POST_LIMIT.check("post:" + u.id(), "Bạn đăng bài quá nhanh, vui lòng thử lại sau ít phút");
        String[] v = readPost(ctx);
        String flag = u.isStaff() ? null : AiAssist.moderate(v[1], v[2], u);
        String status = flag != null || CommunityService.needsReview(u) ? "PENDING" : "PUBLISHED";
        long id = Database.insert("INSERT INTO community_posts(author_id, tag, title, body, image_url, status, ai_flag) VALUES (?,?,?,?,?,?,?)",
                u.id(), v[0], v[1], v[2], v[3], status, flag);
        saveTags(id, ctx);
        CommunityService.touch(u);
        if ("PUBLISHED".equals(status)) afterPublish(id, u.id(), v[0], v[1], v[2], u.fullName());
        else NotificationService.notifyMany(NotificationService.moderatorsFor(u.id()), "MOD",
                (flag != null ? "AI giữ lại bài của " : "Bài mới chờ duyệt từ ") + u.fullName(), NotificationService.snippet(v[1], 140),
                "admin/khong-gian-leader.html", u.id());
        return Map.of("id", id, "status", status, "message", flag != null
                ? "Đã gửi bài. Bộ lọc tự động thấy bài cần xem lại (" + flag + "), Leader sẽ duyệt trước khi hiện."
                : "PENDING".equals(status) ? "Đã gửi bài. Vì tài khoản còn mới, bài sẽ hiện sau khi Leader duyệt."
                : "Đã đăng bài lên bảng tin");
    }

    /** Khi bài lên bảng tin: báo người được @nhắc tên, AI gợi ý lời giải nếu là bài Hỏi đáp. */
    public static void afterPublish(long id, long authorId, String tag, String title, String body, String authorName) {
        NotificationService.notifyMany(NotificationService.mentioned(title + " " + body), "MENTION", authorName + " nhắc đến bạn trong một bài viết",
                NotificationService.snippet(title, 120), "cong-dong.html?post=" + id, authorId);
        if ("HOI_DAP".equals(tag)) AiAssist.autoAnswerAsync(id);
        // Người theo dõi tác giả
        List<Long> fans = new ArrayList<>();
        for (var r : Database.query("SELECT user_id FROM follows WHERE target_type = 'USER' AND target_id = ? LIMIT 500", authorId)) fans.add(((Number) r.get("userId")).longValue());
        NotificationService.notifyMany(fans, "FOLLOW_POST", authorName + " vừa đăng bài mới", NotificationService.snippet(title, 120), "cong-dong.html?post=" + id, authorId);
    }

    static Object update(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        long id = ctx.idParam();
        Map<String, Object> p = Database.queryOne("SELECT author_id, status FROM community_posts WHERE id = ?", id);
        if (p == null) throw ApiException.notFound("bài viết");
        if (((Number) p.get("authorId")).longValue() != u.id()) throw ApiException.forbidden();
        if ("HIDDEN".equals(p.get("status"))) throw ApiException.badRequest("Bài đã bị ẩn, không sửa được. Liên hệ Leader nếu cần.");
        String[] v = readPost(ctx);
        String flag = u.isStaff() ? null : AiAssist.moderate(v[1], v[2], u);
        String status = "PUBLISHED".equals(p.get("status")) ? "PUBLISHED" : (CommunityService.needsReview(u) ? "PENDING" : "PUBLISHED");
        if ("REVISION".equals(p.get("status")) || flag != null) status = "PENDING";
        Database.update("UPDATE community_posts SET tag = ?, title = ?, body = ?, image_url = ?, status = ?, ai_flag = ?, ai_summary = NULL, updated_at = NOW() WHERE id = ?",
                v[0], v[1], v[2], v[3], status, flag, id);
        saveTags(id, ctx);
        return Map.of("ok", true, "status", status);
    }

    static Object delete(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        long id = ctx.idParam();
        Map<String, Object> p = Database.queryOne("SELECT author_id, title FROM community_posts WHERE id = ?", id);
        if (p == null) throw ApiException.notFound("bài viết");
        long author = ((Number) p.get("authorId")).longValue();
        if (author != u.id()) {
            if (!CommunityService.inScope(u, author)) throw ApiException.forbidden();
            AuditService.action(ctx, "POST_DELETE", "POST", id, "Xóa bài cộng đồng \"" + p.get("title") + "\"");
        }
        Database.update("DELETE FROM content_reports WHERE target_type = 'POST' AND target_id = ?", id);
        Database.update("DELETE FROM community_posts WHERE id = ?", id);
        return Map.of("ok", true);
    }

    static void requirePublished(long id) {
        if (Database.count("SELECT COUNT(*) FROM community_posts WHERE id = ? AND status = 'PUBLISHED'", id) == 0)
            throw ApiException.notFound("bài viết");
    }

    static Object like(Ctx ctx) {
        CommunityService.requireActive(ctx);
        AuthUser u = ctx.user;
        long id = ctx.idParam();
        requirePublished(id);
        int removed = Database.update("DELETE FROM community_reactions WHERE post_id = ? AND user_id = ?", id, u.id());
        if (removed == 0) {
            Database.update("INSERT INTO community_reactions(post_id, user_id) VALUES (?,?) ON CONFLICT DO NOTHING", id, u.id());
            Map<String, Object> p = Database.queryOne("SELECT author_id, title FROM community_posts WHERE id = ?", id);
            NotificationService.notify(((Number) p.get("authorId")).longValue(), "LIKE", u.fullName() + " thấy bài của bạn hữu ích",
                    NotificationService.snippet((String) p.get("title"), 120), "cong-dong.html?post=" + id, u.id());
        }
        return Map.of("liked", removed == 0, "likes", Database.count("SELECT COUNT(*) FROM community_reactions WHERE post_id = ?", id));
    }

    static Object save(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        long id = ctx.idParam();
        requirePublished(id);
        int removed = Database.update("DELETE FROM community_saves WHERE post_id = ? AND user_id = ?", id, u.id());
        if (removed == 0) Database.update("INSERT INTO community_saves(post_id, user_id) VALUES (?,?) ON CONFLICT DO NOTHING", id, u.id());
        return Map.of("saved", removed == 0);
    }

    static Object comment(Ctx ctx) {
        CommunityService.requireActive(ctx);
        CommunityService.requireCanPost(ctx.user);
        AuthUser u = ctx.user;
        long id = ctx.idParam();
        requirePublished(id);
        COMMENT_LIMIT.check("cmt:" + u.id(), "Bạn bình luận quá nhanh, vui lòng chờ một chút");
        String body = ctx.body().path("body").asText("").trim();
        if (body.isEmpty()) throw ApiException.badRequest("Vui lòng nhập bình luận");
        if (body.length() > 2000) throw ApiException.badRequest("Bình luận tối đa 2.000 ký tự");
        if (!u.isStaff() && AiAssist.bad(body)) throw ApiException.badRequest("Bình luận có từ ngữ không phù hợp, bạn sửa lại giúp nhé");
        long cid = Database.insert("INSERT INTO community_comments(post_id, author_id, body) VALUES (?,?,?)", id, u.id(), body);
        CommunityService.touch(u);
        Map<String, Object> post = Database.queryOne("SELECT author_id, title FROM community_posts WHERE id = ?", id);
        long postAuthor = ((Number) post.get("authorId")).longValue();
        String link = "cong-dong.html?post=" + id;
        NotificationService.notify(postAuthor, "COMMENT", u.fullName() + " bình luận bài của bạn", NotificationService.snippet(body, 140), link, u.id());
        Set<Long> men = NotificationService.mentioned(body);
        men.remove(postAuthor);
        NotificationService.notifyMany(men, "MENTION", u.fullName() + " nhắc đến bạn trong bình luận", NotificationService.snippet(body, 140), link, u.id());
        return Map.of("id", cid);
    }

    static Object deleteComment(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        long id = ctx.idParam();
        Map<String, Object> c = Database.queryOne("SELECT c.author_id, p.author_id AS post_author FROM community_comments c JOIN community_posts p ON p.id = c.post_id WHERE c.id = ?", id);
        if (c == null) throw ApiException.notFound("bình luận");
        long postAuthor = ((Number) c.get("postAuthor")).longValue();
        if (c.get("authorId") == null) {   // bình luận của trợ lý AI: tác giả bài hoặc Leader ẩn được
            if (postAuthor != u.id() && !CommunityService.inScope(u, postAuthor)) throw ApiException.forbidden();
            Database.update("UPDATE community_comments SET hidden = TRUE WHERE id = ?", id);
            return Map.of("ok", true);
        }
        long author = ((Number) c.get("authorId")).longValue();
        if (author == u.id()) {
            Database.update("DELETE FROM community_comments WHERE id = ?", id);
        } else {
            if (!CommunityService.inScope(u, author)) throw ApiException.forbidden();
            Database.update("UPDATE community_comments SET hidden = TRUE WHERE id = ?", id);
            AuditService.action(ctx, "COMMENT_HIDE", "COMMENT", id, "Ẩn bình luận #" + id);
        }
        Database.update("UPDATE content_reports SET status = 'RESOLVED', handled_by = ?, handled_at = NOW() WHERE target_type = 'COMMENT' AND target_id = ? AND status = 'OPEN'", u.id(), id);
        return Map.of("ok", true);
    }

    /** Báo cáo vi phạm; đủ ngưỡng thì tự ẩn nội dung chờ Leader xem. */
    static Object report(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        REPORT_LIMIT.check("rep:" + u.id(), "Bạn đã gửi quá nhiều báo cáo, vui lòng thử lại sau");
        JsonNode b = ctx.body();
        String type = b.path("type").asText("").toUpperCase(Locale.ROOT);
        long target = b.path("id").asLong(0);
        String reason = b.path("reason").asText("").trim();
        if (reason.length() > 300) reason = reason.substring(0, 300);
        String table = switch (type) {
            case "POST" -> "community_posts";
            case "COMMENT" -> "community_comments";
            case "MESSAGE" -> "chat_messages";
            default -> throw ApiException.badRequest("Loại nội dung không hợp lệ");
        };
        String authorCol = "MESSAGE".equals(type) ? "user_id" : "author_id";
        Map<String, Object> row = Database.queryOne("SELECT " + authorCol + " AS owner FROM " + table + " WHERE id = ?", target);
        if (row == null) throw ApiException.notFound("nội dung");
        if (row.get("owner") != null && ((Number) row.get("owner")).longValue() == u.id()) throw ApiException.badRequest("Bạn không thể báo cáo nội dung của chính mình");
        Database.update("INSERT INTO content_reports(target_type, target_id, reporter_id, reason) VALUES (?,?,?,?) ON CONFLICT DO NOTHING",
                type, target, u.id(), reason.isEmpty() ? null : reason);
        long open = Database.count("SELECT COUNT(*) FROM content_reports WHERE target_type = ? AND target_id = ? AND status = 'OPEN'", type, target);
        if (row.get("owner") != null) NotificationService.notifyMany(NotificationService.moderatorsFor(((Number) row.get("owner")).longValue()), "MOD",
                "Có báo cáo vi phạm mới (" + open + " lượt)", reason.isEmpty() ? null : NotificationService.snippet(reason, 140), "admin/khong-gian-leader.html", u.id());
        boolean hidden = false;
        if (open >= CommunityService.reportThreshold()) {
            hidden = true;
            switch (type) {
                case "POST" -> Database.update("UPDATE community_posts SET status = 'HIDDEN', review_note = 'Tự ẩn do nhiều báo cáo, chờ Leader xem' WHERE id = ? AND status = 'PUBLISHED'", target);
                case "COMMENT" -> Database.update("UPDATE community_comments SET hidden = TRUE WHERE id = ?", target);
                default -> Database.update("UPDATE chat_messages SET hidden = TRUE WHERE id = ?", target);
            }
        }
        return Map.of("ok", true, "message", hidden ? "Cảm ơn bạn. Nội dung đã tạm ẩn để Leader xem xét." : "Cảm ơn bạn. Leader sẽ xem xét báo cáo này.");
    }

    static Object sidebar(Ctx ctx) {
        Map<String, Object> out = new LinkedHashMap<>();
        List<Map<String, Object>> topics = new ArrayList<>();
        for (var t : CommunityService.TAGS.entrySet()) {
            topics.add(Map.of("tag", t.getKey(), "label", t.getValue(),
                    "count", Database.count("SELECT COUNT(*) FROM community_posts WHERE status = 'PUBLISHED' AND tag = ?", t.getKey())));
        }
        out.put("topics", topics);
        // Điểm tuần = lượt "Hữu ích" người khác bấm cho bài của mình trong 7 ngày
        boolean month = "month".equals(ctx.q("period"));
        out.put("period", month ? "month" : "week");
        // Điểm = lượt "Hữu ích" người khác bấm (1 điểm) + câu trả lời được chọn là lời giải hay nhất (5 điểm)
        out.put("top", Database.query("SELECT u.id, u.username, u.full_name AS name, " + CommunityService.AVATAR_SQL + " AS avatar, SUM(pts) AS points FROM (" +
                "SELECT p.author_id AS uid, 1 AS pts FROM community_reactions r JOIN community_posts p ON p.id = r.post_id " +
                "WHERE r.created_at > " + (month ? "date_trunc('month', NOW())" : "NOW() - INTERVAL '7 days'") + " AND r.user_id <> p.author_id AND p.status = 'PUBLISHED' " +
                "UNION ALL SELECT c.author_id, 5 FROM community_posts p JOIN community_comments c ON c.id = p.solved_comment_id " +
                "WHERE c.author_id IS NOT NULL AND c.author_id <> p.author_id AND p.updated_at > " + (month ? "date_trunc('month', NOW())" : "NOW() - INTERVAL '7 days'") +
                ") x JOIN users u ON u.id = x.uid GROUP BY u.id ORDER BY points DESC, u.full_name LIMIT " + (month ? 10 : 5)));
        out.put("unsolved", Database.count("SELECT COUNT(*) FROM community_posts WHERE status = 'PUBLISHED' AND tag = 'HOI_DAP' AND solved_comment_id IS NULL"));
        out.put("weekPosts", Database.count("SELECT COUNT(*) FROM community_posts WHERE status = 'PUBLISHED' AND created_at > NOW() - INTERVAL '7 days'"));
        out.put("threshold", CommunityService.reportThreshold());
        return out;
    }

    /** Người hỏi (hoặc Leader) chọn một bình luận làm lời giải hay nhất; gửi commentId = null để bỏ chọn. */
    static Object solve(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        long id = ctx.idParam();
        Map<String, Object> p = Database.queryOne("SELECT author_id, title, tag, status FROM community_posts WHERE id = ?", id);
        if (p == null || !"PUBLISHED".equals(p.get("status"))) throw ApiException.notFound("bài viết");
        long author = ((Number) p.get("authorId")).longValue();
        if (!"HOI_DAP".equals(p.get("tag"))) throw ApiException.badRequest("Chỉ bài Hỏi đáp mới chọn lời giải");
        if (author != u.id() && !CommunityService.inScope(u, author)) throw ApiException.forbidden();
        JsonNode b = ctx.body();
        Long cid = b.hasNonNull("commentId") ? b.path("commentId").asLong() : null;
        if (cid != null) {
            Map<String, Object> c = Database.queryOne("SELECT author_id FROM community_comments WHERE id = ? AND post_id = ? AND NOT hidden", cid, id);
            if (c == null) throw ApiException.notFound("bình luận");
            Database.update("UPDATE community_posts SET solved_comment_id = ?, updated_at = NOW() WHERE id = ?", cid, id);
            if (c.get("authorId") != null) NotificationService.notify(((Number) c.get("authorId")).longValue(), "SOLVED",
                    "Câu trả lời của bạn được chọn là lời giải hay nhất (+5 điểm)", NotificationService.snippet((String) p.get("title"), 120), "cong-dong.html?post=" + id, u.id());
        } else {
            Database.update("UPDATE community_posts SET solved_comment_id = NULL WHERE id = ?", id);
        }
        return Map.of("ok", true, "solvedCommentId", cid == null ? 0 : cid);
    }

    /** Trang hồ sơ cộng đồng của một thành viên. */
    static Object profile(Ctx ctx) {
        String username = ctx.pathParams.get("username").toLowerCase(Locale.ROOT);
        Map<String, Object> u = Database.queryOne("SELECT u.id, u.username, u.full_name, u.role, u.created_at, u.last_seen_at, u.cover_url, u.bio_long, u.skills_json, u.socials, u.pinned_post_id, u.cv_public, " +
                "COALESCE(m.school, u.school) AS school, COALESCE(m.major, u.major) AS major, m.position, m.short_bio, m.field, m.slug AS profile_slug, m.is_key_member, " +
                CommunityService.AVATAR_SQL + " AS avatar FROM users u LEFT JOIN members m ON m.user_id = u.id WHERE u.username = ? AND u.status = 'ACTIVE' LIMIT 1", username);
        if (u == null) throw ApiException.notFound("thành viên");
        long uid = ((Number) u.get("id")).longValue();
        if (!Boolean.TRUE.equals(u.get("isKeyMember"))) u.remove("profileSlug");
        u.remove("isKeyMember");
        u.put("badge", CommunityService.roleLabel(u.get("role")));
        u.put("badges", CommunityService.badges(uid));
        u.put("groups", Database.query("SELECT g.name, gm.role_label FROM group_members gm JOIN crew_groups g ON g.id = gm.group_id WHERE gm.user_id = ? ORDER BY g.name", uid));
        u.put("stats", Database.queryOne("SELECT " +
                "(SELECT COUNT(*) FROM community_posts WHERE author_id = ? AND status = 'PUBLISHED') AS posts, " +
                "(SELECT COUNT(*) FROM community_comments WHERE author_id = ? AND NOT hidden) AS comments, " +
                "(SELECT COUNT(*) FROM community_reactions r JOIN community_posts p ON p.id = r.post_id WHERE p.author_id = ? AND r.user_id <> ?) AS likes, " +
                "(SELECT COUNT(*) FROM community_posts p JOIN community_comments c ON c.id = p.solved_comment_id WHERE c.author_id = ?) AS solved",
                uid, uid, uid, uid, uid));
        u.put("isMe", ctx.user != null && ctx.user.id() == uid);
        u.put("followers", Database.count("SELECT COUNT(*) FROM follows WHERE target_type = 'USER' AND target_id = ?", uid));
        u.put("following", Database.count("SELECT COUNT(*) FROM follows WHERE user_id = ?", uid));
        u.put("iFollow", ctx.user != null && Database.count("SELECT COUNT(*) FROM follows WHERE user_id = ? AND target_type = 'USER' AND target_id = ?", ctx.user.id(), uid) > 0);
        Object pin = u.remove("pinnedPostId");
        if (pin != null) u.put("pinnedPost", Database.queryOne("SELECT id, tag, title, LEFT(body, 280) AS excerpt, created_at FROM community_posts WHERE id = ? AND author_id = ? AND status = 'PUBLISHED'", pin, uid));
        u.put("projects", Database.query("SELECT DISTINCT p.id, p.title, p.slug FROM projects p JOIN project_members pm ON pm.project_id = p.id LEFT JOIN members m ON m.id = pm.member_id " +
                "WHERE p.is_published AND (m.user_id = ? OR p.leader_user_id = ?) ORDER BY p.id DESC LIMIT 12", uid, uid));
        u.put("blocked", ctx.user != null && Database.count("SELECT COUNT(*) FROM user_blocks WHERE user_id = ? AND blocked_id = ?", ctx.user.id(), uid) > 0);
        if (ctx.user == null) u.remove("lastSeenAt");
        return u;
    }

    /** Gợi ý tên khi gõ @ (thành viên đã đăng nhập). */
    static Object mentionSearch(Ctx ctx) {
        ctx.requireUser();
        String q = Optional.ofNullable(ctx.q("q")).orElse("").trim().toLowerCase(Locale.ROOT);
        String like = q.replace("%", "\\%").replace("_", "\\_") + "%";
        return Map.of("users", Database.query("SELECT u.username, u.full_name, " + CommunityService.AVATAR_SQL + " AS avatar FROM users u WHERE u.status = 'ACTIVE' AND " +
                "(u.username ILIKE ? OR u.full_name ILIKE ? OR u.full_name ILIKE ?) ORDER BY u.last_seen_at DESC NULLS LAST LIMIT 8", like, like, "% " + like));
    }

    /** Trang chủ: 3 bài mới nhất + hoạt động gần nhất của các kênh chat (khách chỉ thấy tên kênh và thời gian). */
    static Object highlights(Ctx ctx) {
        List<Map<String, Object>> posts = Database.query("SELECT p.id, p.tag, p.title, p.created_at, u.full_name AS author_name, " +
                "(SELECT COUNT(*) FROM community_comments c WHERE c.post_id = p.id AND NOT c.hidden) AS comments " +
                "FROM community_posts p JOIN users u ON u.id = p.author_id WHERE p.status = 'PUBLISHED' ORDER BY p.created_at DESC LIMIT 3");
        for (var p : posts) p.put("tagLabel", CommunityService.TAGS.get(String.valueOf(p.get("tag"))));
        boolean member = ctx.user != null;
        List<Map<String, Object>> channels = Database.query("SELECT c.slug, c.description, " +
                "(SELECT MAX(m.created_at) FROM chat_messages m WHERE m.channel_id = c.id AND NOT m.hidden AND m.for_user_id IS NULL) AS last_at, " +
                "(SELECT m.body FROM chat_messages m WHERE m.channel_id = c.id AND NOT m.hidden AND m.for_user_id IS NULL ORDER BY m.id DESC LIMIT 1) AS last_body " +
                "FROM chat_channels c WHERE NOT c.is_bot ORDER BY last_at DESC NULLS LAST, c.sort_order LIMIT 3");
        for (var c : channels) {
            String body = (String) c.remove("lastBody");
            if (member && body != null) c.put("last", body.length() > 90 ? body.substring(0, 90) + "…" : body);
        }
        return Map.of("posts", posts, "channels", channels,
                "online", Database.count("SELECT COUNT(*) FROM users WHERE last_seen_at > NOW() - INTERVAL '3 minutes'"));
    }
}

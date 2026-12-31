package vn.metamindcrew.controller;

import com.fasterxml.jackson.databind.JsonNode;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.http.ApiException;
import vn.metamindcrew.http.Ctx;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.security.AuthUser;
import vn.metamindcrew.service.AiAssist;
import vn.metamindcrew.service.AiService;
import vn.metamindcrew.service.CommunityService;

import java.util.Map;

/** Một cổng cho các nút "AI giúp" trên giao diện. Có giới hạn lượt / người / ngày như trợ lý hỏi đáp. */
public final class AssistController {
    private AssistController() {}

    public static void register(Router r) {
        r.post("/api/ai/assist", AssistController::assist);
        r.get("/api/ai/status", ctx -> Map.of("available", AiService.available()));
    }

    static Object assist(Ctx ctx) {
        AuthUser u = ctx.requireUser();
        JsonNode b = ctx.body();
        String kind = b.path("kind").asText("");
        return switch (kind) {
            case "improve_post" -> AiAssist.improvePost(b.path("title").asText(""), b.path("body").asText(""), u);
            case "summarize_post" -> AiAssist.summarizePost(b.path("postId").asLong(), u);
            case "teammates" -> AiAssist.teammates(b.hasNonNull("postId") ? b.path("postId").asLong() : null, u);
            case "poll_options" -> AiAssist.pollOptions(b.path("question").asText(""), u);
            case "announce" -> {
                ctx.requirePermission("COMMUNITY_MODERATE");
                long gid = b.path("groupId").asLong();
                CommunityService.requireGroup(u, gid);
                Map<String, Object> g = Database.queryOne("SELECT name FROM crew_groups WHERE id = ?", gid);
                yield AiAssist.draftAnnouncement(b.path("idea").asText(""), (String) g.get("name"), u);
            }
            case "email_draft" -> {
                ctx.requirePermission("STAFF_MANAGEMENT");
                String idea = b.path("idea").asText("").trim();
                if (idea.length() < 5 || idea.length() > 2000) throw ApiException.badRequest("Ghi ý chính 5–2000 ký tự");
                var j = vn.metamindcrew.service.AiAssist.json("Bạn soạn email của ban điều phối cộng đồng sinh viên Meta-mind-crew gửi thành viên. Giọng thân thiện, rõ ràng, tiếng Việt chuẩn. " +
                        "Không bịa thông tin (ngày giờ, địa điểm, link) ngoài ý chính. Không ghi lời chào đầu thư (hệ thống tự thêm \"Chào <tên>\"). Trả JSON {\"subject\": \"tiêu đề ≤ 80 ký tự\", \"body\": \"nội dung, các đoạn cách nhau một dòng trống, có thể dùng **in đậm**\"}.",
                        "Ý chính: " + idea, u, "EMAIL_DRAFT", 900);
                if (j == null || j.path("body").asText("").isBlank()) throw new ApiException(503, "AI chưa trả lời được. Kiểm tra khóa AI ở Quản lý AI hoặc tự soạn.");
                yield Map.of("subject", j.path("subject").asText(""), "body", j.path("body").asText(""));
            }
            default -> throw ApiException.badRequest("Tác vụ AI không hợp lệ");
        };
    }
}

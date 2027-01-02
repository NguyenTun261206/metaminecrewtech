package vn.metamindcrew;

import vn.metamindcrew.config.AppConfig;
import vn.metamindcrew.controller.*;
import vn.metamindcrew.db.Database;
import vn.metamindcrew.db.Migrator;
import vn.metamindcrew.http.HttpApp;
import vn.metamindcrew.http.Router;
import vn.metamindcrew.service.BackupService;

import java.time.Duration;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Điểm khởi động backend Meta-mind-crew.
 * Java 21 thuần + JDBC PostgreSQL (Neon) — không dùng framework.
 */
public class Main {
    public static void main(String[] args) throws Exception {
        System.setProperty("java.awt.headless", "true");
        // In log tiếng Việt đúng dấu trên mọi hệ điều hành
        System.setOut(new java.io.PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.out), true, java.nio.charset.StandardCharsets.UTF_8));
        System.setErr(new java.io.PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.err), true, java.nio.charset.StandardCharsets.UTF_8));
        AppConfig cfg = AppConfig.get();
        Database.init(cfg);
        Migrator.run(cfg);
        try { vn.metamindcrew.service.CommunityService.ensureChannels(); } catch (Exception e) { System.err.println("[CHAT] " + e.getMessage()); }

        Router router = new Router();
        PublicController.register(router);
        vn.metamindcrew.controller.CalendarController.register(router);
        vn.metamindcrew.controller.FeatureController.register(router);
        vn.metamindcrew.controller.LearnController.register(router);
        vn.metamindcrew.controller.SiteController.register(router);
        vn.metamindcrew.controller.OpsController.register(router);
        vn.metamindcrew.controller.GrowthController.register(router);
        vn.metamindcrew.controller.OrgController.register(router);
        vn.metamindcrew.controller.SocialController.register(router);
        vn.metamindcrew.controller.SmartController.register(router);
        vn.metamindcrew.controller.SchoolController.register(router);
        vn.metamindcrew.controller.ProjectController.register(router);
        vn.metamindcrew.controller.AssistantController.register(router);
        vn.metamindcrew.controller.TwoFactorController.register(router);
        AuthController.register(router);
        DashboardController.register(router);
        UserAdminController.register(router);
        ContentAdminController.register(router);
        SystemAdminController.register(router);
        vn.metamindcrew.controller.MediaController.register(router);
        vn.metamindcrew.controller.MemberController.register(router);
        vn.metamindcrew.controller.CommunityController.register(router);
        vn.metamindcrew.controller.ChatController.register(router);
        vn.metamindcrew.controller.LeaderController.register(router);
        vn.metamindcrew.controller.NotificationController.register(router);
        vn.metamindcrew.controller.AssistController.register(router);
        vn.metamindcrew.controller.DocumentController.register(router);
        vn.metamindcrew.controller.AccountController.register(router);
        vn.metamindcrew.controller.EngageController.register(router);
        vn.metamindcrew.controller.TrustController.register(router);
        vn.metamindcrew.controller.PathController.register(router);
        vn.metamindcrew.controller.PulseController.register(router);
        vn.metamindcrew.controller.PlannerController.register(router);
        vn.metamindcrew.controller.AiOllamaController.register(router);

        // Chuyển đổi dữ liệu một lần (nhanh; lần sau gần như tức thì) chạy TRƯỚC khi nhận yêu cầu,
        // để người dùng không gặp danh mục trường đang nạp dở hay khóa AI chưa được đổi mô hình.
        safe("cleanInAppErrors", vn.metamindcrew.controller.OpsController::cleanInAppErrors);
        safe("migrateRetiredModels", vn.metamindcrew.service.AiKeyService::migrateRetiredModels);
        safe("backfill", vn.metamindcrew.service.EmailVerifyService::backfill);
        safe("seed", vn.metamindcrew.service.SchoolService::seed);
        safe("backfillLeaderProfiles", vn.metamindcrew.controller.MemberController::backfillLeaderProfiles);

        new HttpApp(router, cfg).start();
        scheduleAutoBackup(cfg);
        vn.metamindcrew.service.NotificationService.startScheduler(cfg.timezone);
        vn.metamindcrew.controller.MediaController.recropOldAvatars();
        vn.metamindcrew.service.TelegramService.startPolling();
        // v17: nạp sẵn model Ollama, cập nhật kiến thức AI mỗi 10 phút (chạy nền, không làm chậm khởi động)
        java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> { Thread t = new Thread(r, "ai-knowledge"); t.setDaemon(true); return t; })
                .scheduleWithFixedDelay(() -> { try { vn.metamindcrew.service.KnowledgeService.tick(); vn.metamindcrew.service.PlannerSmart.tick(); } catch (Throwable e) { System.err.println("[AI] " + e.getMessage()); } }, 20, 60, TimeUnit.SECONDS);
    }

    /** Một bước chuyển đổi lỗi không được làm máy chủ dừng khởi động. */
    private static void safe(String name, Runnable r) {
        try { r.run(); } catch (Exception e) { System.err.println("[MMC] Bước khởi động " + name + " lỗi: " + e.getMessage()); }
    }

    /** Sao lưu tự động lúc 02:00 mỗi ngày (giờ Việt Nam). */
    private static void scheduleAutoBackup(AppConfig cfg) {
        ZoneId zone = ZoneId.of(cfg.timezone);
        ScheduledExecutorService ses = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "auto-backup");
            t.setDaemon(true);
            return t;
        });
        ZonedDateTime now = ZonedDateTime.now(zone);
        ZonedDateTime next = now.withHour(2).withMinute(0).withSecond(0).withNano(0);
        if (!next.isAfter(now)) next = next.plusDays(1);
        long delay = Duration.between(now, next).toMillis();
        ses.scheduleAtFixedRate(() -> {
            try {
                var bk = BackupService.create("AUTO", null, zone);
                if (ZonedDateTime.now(zone).getDayOfWeek() == java.time.DayOfWeek.SUNDAY && vn.metamindcrew.service.SettingsService.flag("backup_offsite", true))
                    BackupService.sendOffsite(((Number) bk.get("id")).longValue());
                vn.metamindcrew.service.NotificationService.notifyMany(vn.metamindcrew.service.NotificationService.admins(), "SYSTEM",
                        "Sao lưu tự động đã xong", "Bản sao lưu đêm nay đã được lưu an toàn.", "admin/sao-luu.html", null);
            } catch (Exception e) {
                System.err.println("[BACKUP] Lỗi sao lưu tự động: " + e.getMessage());
            }
            // Kiểm tra trợ lý AI mỗi đêm bằng bộ câu hỏi chuẩn (chỉ khi có khóa AI)
            try {
                if (vn.metamindcrew.service.AiService.available()) vn.metamindcrew.service.AssistantCheckService.run(null, "NIGHTLY");
            } catch (Exception e) {
                System.err.println("[AI-CHECK] " + e.getMessage());
            }
        }, delay, TimeUnit.DAYS.toMillis(1), TimeUnit.MILLISECONDS);
    }
}

package vn.metamindcrew.security;

/** Người dùng đã xác thực (lấy từ phiên đăng nhập). */
public record AuthUser(long id, String username, String fullName, String role) {
    public boolean isAdmin() { return "ADMIN".equals(role); }
    public boolean isStaff() { return "ADMIN".equals(role) || "LEADER".equals(role); }
}

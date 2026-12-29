package vn.metamindcrew.http;

/** Lỗi trả về cho client với mã HTTP và thông báo tiếng Việt. */
public class ApiException extends RuntimeException {
    public final int status;

    public ApiException(int status, String message) {
        super(message);
        this.status = status;
    }

    public static ApiException badRequest(String m) { return new ApiException(400, m); }
    public static ApiException unauthorized() { return new ApiException(401, "Bạn cần đăng nhập để tiếp tục"); }
    public static ApiException forbidden() { return new ApiException(403, "Bạn không có quyền thực hiện thao tác này"); }
    public static ApiException notFound(String what) { return new ApiException(404, "Không tìm thấy " + what); }
    public static ApiException conflict(String m) { return new ApiException(409, m); }
}

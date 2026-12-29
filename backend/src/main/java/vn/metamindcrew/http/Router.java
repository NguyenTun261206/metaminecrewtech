package vn.metamindcrew.http;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Bộ định tuyến đơn giản: "GET /api/admin/users/{id}" → handler. */
public class Router {

    @FunctionalInterface
    public interface Handler {
        Object handle(Ctx ctx) throws Exception;
    }

    private record Route(String method, Pattern pattern, List<String> params, Handler handler) {}

    private final List<Route> routes = new ArrayList<>();

    public Router get(String path, Handler h) { return add("GET", path, h); }
    public Router post(String path, Handler h) { return add("POST", path, h); }
    public Router put(String path, Handler h) { return add("PUT", path, h); }
    public Router delete(String path, Handler h) { return add("DELETE", path, h); }

    public Router add(String method, String path, Handler h) {
        List<String> names = new ArrayList<>();
        Matcher m = Pattern.compile("\\{(\\w+)}").matcher(path);
        StringBuilder regex = new StringBuilder();
        int last = 0;
        while (m.find()) {
            regex.append(Pattern.quote(path.substring(last, m.start())));
            regex.append("([^/]+)");
            names.add(m.group(1));
            last = m.end();
        }
        regex.append(Pattern.quote(path.substring(last)));
        routes.add(new Route(method, Pattern.compile("^" + regex + "/?$"), names, h));
        return this;
    }

    /** Trả về handler phù hợp; null nếu không có đường dẫn; ném 405 nếu sai method. */
    public Handler match(Ctx ctx) {
        boolean pathExists = false;
        for (Route r : routes) {
            Matcher m = r.pattern.matcher(ctx.path);
            if (!m.matches()) continue;
            pathExists = true;
            if (!r.method.equals(ctx.method)) continue;
            for (int i = 0; i < r.params.size(); i++) ctx.pathParams.put(r.params.get(i), m.group(i + 1));
            return r.handler;
        }
        if (pathExists) throw new ApiException(405, "Phương thức không được hỗ trợ");
        return null;
    }
}

package vn.metamindcrew.util;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

/**
 * Tự căn ảnh đại diện thành ảnh vuông, giữ khuôn mặt ở giữa và chừa khoảng trên đầu (không mất tóc).
 * Cách làm: tìm vùng màu da (YCbCr) trên ảnh thu nhỏ; vùng da phía trên cùng thường là mặt.
 * Không thấy da thì lấy phần trên (ảnh dọc) hoặc chính giữa (ảnh ngang).
 */
public final class SmartCrop {
    private SmartCrop() {}

    /** Trả ảnh JPEG vuông (cạnh tối đa maxSide), hoặc null nếu không đọc được / đã vuông sẵn. */
    public static byte[] square(byte[] data, int maxSide) {
        try {
            BufferedImage src = ImageIO.read(new ByteArrayInputStream(data));
            if (src == null) return null;
            int w = src.getWidth(), h = src.getHeight();
            if (Math.abs(w - h) <= Math.max(2, Math.min(w, h) / 50)) return null;   // đã gần vuông
            int side = Math.min(w, h);
            int[] box = faceBox(src);
            int x, y;
            if (h > w) {
                x = 0;
                if (box != null) {
                    int faceH = box[3] - box[1];
                    int top = box[1] - Math.max(faceH * 6 / 10, side / 8);          // chừa tóc + khoảng trống
                    int center = (box[1] + box[3]) / 2;
                    y = Math.min(top, center - side * 45 / 100);
                } else {
                    y = (int) Math.min(h - side, h * 0.06);
                }
                y = Math.max(0, Math.min(h - side, y));
            } else {
                y = 0;
                x = box != null ? (box[0] + box[2]) / 2 - side / 2 : (w - side) / 2;
                x = Math.max(0, Math.min(w - side, x));
            }
            int out = Math.min(maxSide, side);
            BufferedImage dst = new BufferedImage(out, out, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = dst.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, out, out);
            g.drawImage(src, 0, 0, out, out, x, y, x + side, y + side, null);
            g.dispose();
            return jpeg(dst, 0.88f);
        } catch (Exception e) {
            return null;
        }
    }

    static boolean skin(int rgb) {
        int r = (rgb >> 16) & 0xFF, gr = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        double cb = 128 - 0.168736 * r - 0.331264 * gr + 0.5 * b;
        double cr = 128 + 0.5 * r - 0.418688 * gr - 0.081312 * b;
        double yy = 0.299 * r + 0.587 * gr + 0.114 * b;
        return yy > 40 && cb >= 77 && cb <= 127 && cr >= 133 && cr <= 173 && r > b && r > gr - 10;
    }

    /** Khung bao vùng da lớn nhất ở nửa trên ảnh, theo toạ độ ảnh gốc: {x1, y1, x2, y2}. */
    static int[] faceBox(BufferedImage src) {
        int w = src.getWidth(), h = src.getHeight();
        int sw = 96, sh = Math.max(1, h * sw / w);
        if (sh > 240) { sh = 240; sw = Math.max(1, w * sh / h); }
        BufferedImage s = new BufferedImage(sw, sh, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = s.createGraphics();
        g.drawImage(src, 0, 0, sw, sh, null);
        g.dispose();
        boolean[][] m = new boolean[sh][sw];
        int total = 0;
        for (int yy = 0; yy < sh; yy++) for (int xx = 0; xx < sw; xx++) if (skin(s.getRGB(xx, yy))) { m[yy][xx] = true; total++; }
        if (total < sw * sh / 200) return null;
        // Dòng da đầu tiên đủ dày (mặt), xét trong 75% chiều cao phía trên
        int minRun = Math.max(2, sw / 14), faceTop = -1;
        for (int yy = 0; yy < sh * 3 / 4 && faceTop < 0; yy++) {
            int c = 0;
            for (int xx = 0; xx < sw; xx++) if (m[yy][xx]) c++;
            if (c >= minRun) faceTop = yy;
        }
        if (faceTop < 0) return null;
        // Mặt cao khoảng bằng bề rộng vùng da ở dòng đó * 1.4; lấy tâm ngang theo vùng da trong dải này
        int bandEnd = Math.min(sh, faceTop + Math.max(4, sw / 3));
        long sx = 0; int n = 0, minX = sw, maxX = 0;
        for (int yy = faceTop; yy < bandEnd; yy++) for (int xx = 0; xx < sw; xx++) if (m[yy][xx]) { sx += xx; n++; minX = Math.min(minX, xx); maxX = Math.max(maxX, xx); }
        if (n == 0) return null;
        int faceW = Math.max(sw / 8, maxX - minX + 1);
        int cx = (int) (sx / n);
        int x1 = Math.max(0, cx - faceW / 2), x2 = Math.min(sw, cx + faceW / 2);
        int y1 = faceTop, y2 = Math.min(sh, faceTop + faceW * 14 / 10);
        double k = (double) w / sw;
        return new int[]{(int) (x1 * k), (int) (y1 * k), (int) (x2 * k), (int) (y2 * k)};
    }

    public static byte[] jpeg(BufferedImage img, float q) throws Exception {
        ImageWriter wr = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (MemoryCacheImageOutputStream out = new MemoryCacheImageOutputStream(bos)) {
            wr.setOutput(out);
            ImageWriteParam p = wr.getDefaultWriteParam();
            p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            p.setCompressionQuality(q);
            wr.write(null, new IIOImage(img, null, null), p);
        } finally {
            wr.dispose();
        }
        return bos.toByteArray();
    }
}

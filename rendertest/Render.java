import android.graphics.Canvas; import android.graphics.Rect;
import de.hitzler.motorwerk.Hub; import de.hitzler.motorwerk.car.GaugeRenderer;
import org.json.JSONObject; import java.awt.image.BufferedImage; import java.io.File; import javax.imageio.ImageIO;
public class Render {
    static final int W = 1540, H = 720; static final Rect AREA = new Rect(150, 0, 1540, 720); static final float DP = 1.5f;
    static boolean NIGHT = false, BAND = false; static String LAY = "raster"; static int ZOOM = -1;
    static void shot(String name, String theme, String tiles) throws Exception {
        JSONObject cfg = new JSONObject("{\"accent\":\"#e8b04b\",\"nightAccent\":\"#c8442f\",\"shift\":{\"on\":true,\"rpm\":3000},\"auto\":{\"band\":" + BAND + ",\"theme\":\"" + theme + "\",\"pages\":[{\"layout\":\"" + LAY + "\",\"tiles\":[" + tiles + "]}]}}");
        BufferedImage b = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D g0 = b.createGraphics(); g0.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON); g0.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        GaugeRenderer r = new GaugeRenderer(); r.zoom = ZOOM;
        r.draw(new Canvas(g0, W, H), W, H, AREA, DP, cfg, 0, NIGHT);
        java.awt.Graphics2D g = b.createGraphics(); g.setColor(new java.awt.Color(0x14, 0x14, 0x14)); g.fillRect(0, 0, 150, H);
        g.setColor(new java.awt.Color(0x33, 0x33, 0x33)); for (int i = 0; i < 4; i++) g.fillRoundRect(45, 150 + i * 120, 60, 60, 18, 18);
        ImageIO.write(b, "png", new File("out/" + name + ".png"));
        if (name.equals("hit")) System.out.println("hit " + r.hit(300, 100) + " " + r.hit(1000, 100) + " " + r.hit(1400, 600) + " " + r.hit(1000, 600));
    }
    static String t(String id, String s, int x, int y, int w, int h) { return "{\"id\":\"" + id + "\",\"s\":\"" + s + "\",\"x\":" + x + ",\"y\":" + y + ",\"w\":" + w + ",\"h\":" + h + "}"; }
    static String t(String id, String s) { return "{\"id\":\"" + id + "\",\"s\":\"" + s + "\"}"; }
    public static void main(String[] a) throws Exception {
        Hub.state = Hub.CONNECTED;
        Hub.put("0D", 87); Hub.put("0C", 2350); Hub.put("05", 91); Hub.put("KV", 6.4); Hub.put("04", 43); Hub.put("42", 14.1); Hub.put("11", 27); Hub.put("2F", 62); Hub.put("5C", 104); Hub.put("LD", 0.62); Hub.put("ZH", 6.8); Hub.put("XR", 5240);
        for (int i = 0; i < 90; i++) { Hub.pushHist("KV", 6.4 + 2.2 * Math.sin(i / 9.0) + 0.9 * Math.sin(i / 2.3)); Hub.pushHist("0C", 2350 + 900 * Math.sin(i / 11.0) + 250 * Math.sin(i / 3.1)); Hub.pushHist("LD", 0.4 + 0.5 * Math.sin(i / 7.0)); Hub.pushHist("05", 40 + i * 0.6 + 4 * Math.sin(i / 5.0)); }
        String mix = t("0D", "tacho", 0, 0, 2, 2) + "," + t("0C", "bogen", 2, 0, 1, 1) + "," + t("05", "ring", 3, 0, 1, 1) + "," + t("LD", "verlauf", 2, 1, 2, 1);
        String wide = t("0C", "block", 0, 0, 4, 1) + "," + t("05", "halb", 0, 1, 1, 1) + "," + t("5C", "saeule", 1, 1, 1, 1) + "," + t("KV", "zahl", 2, 1, 1, 1) + "," + t("04", "balken", 3, 1, 1, 1);
        String eight = t("0D", "bogen", 0, 0, 1, 1) + "," + t("0C", "segment", 1, 0, 1, 1) + "," + t("05", "zeiger", 2, 0, 1, 1) + "," + t("5C", "ring", 3, 0, 1, 1) + "," + t("LD", "zahl", 0, 1, 1, 1) + "," + t("KV", "verlauf", 1, 1, 1, 1) + "," + t("04", "block", 2, 1, 1, 1) + "," + t("42", "halb", 3, 1, 1, 1);
        for (String th : new String[]{"klar", "cockpit", "karten", "digital", "bernstein", "retro", "renn", "polar", "terminal", "hell", "abendrot", "edel"}) { shot("g_" + th + "_mix", th, mix); shot("g_" + th + "_breit", th, wide); shot("g_" + th + "_acht", th, eight); }
        BAND = true; Hub.put("0C", 900); shot("band_leerlauf", "klar", mix); Hub.put("0C", 1900); shot("band_1900", "klar", mix); NIGHT = true; shot("band_nacht", "klar", mix); NIGHT = false; Hub.put("0C", 2350); BAND = false;
        String neu = t("0C", "schraeg", 0, 0, 2, 1) + "," + t("0D", "faecher", 2, 0, 1, 1) + "," + t("05", "punkte", 3, 0, 1, 1) + "," + t("04", "hud", 0, 1, 1, 1) + "," + t("2F", "fuell", 1, 1, 1, 1) + "," + t("5C", "skala", 2, 1, 1, 1) + "," + t("LD", "treppe", 3, 1, 1, 1);
        String gross = t("0D", "faecher", 0, 0, 2, 2) + "," + t("0C", "treppe", 2, 0, 2, 1) + "," + t("0C", "skala", 2, 1, 2, 1);
        for (String th : new String[]{"klar", "cockpit", "karten", "digital", "retro", "abendrot"}) { shot("n_" + th, th, neu); shot("n_" + th + "_gross", th, gross); }
        shot("hit", "klar", mix);
        NIGHT = true; shot("g_digital_nacht", "digital", mix); NIGHT = false; ZOOM = 1; shot("g_zoom", "cockpit", mix); ZOOM = -1;
        NIGHT = true; shot("g_cockpit_nacht", "cockpit", mix); NIGHT = false;
        String mi = t("0D", "bogen") + "," + t("0C", "bogen") + "," + t("05", "bogen") + "," + t("KV", "bogen") + "," + t("5C", "bogen") + "," + t("LD", "bogen");
        String qu = t("0C", "bogen") + "," + t("0D", "bogen") + "," + t("05", "bogen") + "," + t("5C", "bogen") + "," + t("LD", "bogen") + "," + t("KV", "bogen");
        for (String th : new String[]{"klar", "digital", "retro", "abendrot"}) { LAY = "mitte"; shot("p_mitte_" + th, th, mi); LAY = "quer"; shot("p_quer_" + th, th, qu); }
        shot("p_quer_teil", "abendrot", t("0D", "bogen").replace("}", ",\"q\":1}") + "," + t("05", "bogen").replace("}", ",\"q\":4}") + "," + t("5C", "bogen").replace("}", ",\"q\":2}")); shot("p_quer_voll", "abendrot", t("0D", "bogen") + "," + t("0C", "bogen") + "," + t("05", "bogen") + "," + t("5C", "bogen") + "," + t("LD", "bogen") + "," + t("KV", "bogen")); shot("p_quer_band", "abendrot", t("0C", "bogen").replace("}", ",\"q\":0}"));
        String lc = t("0D", "bogen") + "," + t("0C", "bogen") + "," + t("05", "bogen") + "," + t("KV", "bogen") + "," + t("42", "bogen") + "," + t("LD", "bogen");
        LAY = "lcd"; for (String th : new String[]{"terminal", "klar", "retro", "digital"}) shot("l_" + th, th, lc); shot("l_rpm", "terminal", t("0C", "bogen") + "," + t("0D", "bogen"));
        Hub.put("A6", 114597.3); Hub.put("TK", 19.9);
        shot("l_km", "terminal", t("0D", "bogen") + "," + t("0C", "bogen") + "," + t("A6", "bogen") + "," + t("UH", "bogen") + "," + t("TK", "bogen") + "," + t("05", "bogen"));
        LAY = "quer"; shot("l_kmq", "klar", t("0D", "bogen") + "," + t("A6", "bogen") + "," + t("UH", "bogen") + "," + t("TK", "bogen") + "," + t("05", "bogen") + "," + t("KV", "bogen"));
        LAY = "raster"; shot("l_kmr", "terminal", t("A6", "ziffer", 0, 0, 2, 1) + "," + t("UH", "ziffer", 2, 0, 1, 1) + "," + t("TK", "ziffer", 3, 0, 1, 1) + "," + t("UH", "zahl", 0, 1, 2, 1) + "," + t("A6", "zahl", 2, 1, 1, 1) + "," + t("0C", "ziffer", 3, 1, 1, 1));
        LAY = "raster"; shot("l_tiles", "terminal", t("0C", "ziffer", 0, 0, 2, 1) + "," + t("05", "ziffer", 2, 0, 1, 1) + "," + t("LD", "ziffer", 3, 0, 1, 1) + "," + t("0D", "tacho", 0, 1, 1, 1) + "," + t("KV", "fuell", 1, 1, 1, 1) + "," + t("04", "schraeg", 2, 1, 2, 1));
        LAY = "raster"; shot("p_tafel", "cockpit", t("0D", "tacho", 1, 0, 2, 2) + "," + t("0C", "bogen", 0, 0, 1, 1) + "," + t("05", "ring", 0, 1, 1, 1) + "," + t("LD", "segment", 3, 0, 1, 1) + "," + t("5C", "ring", 3, 1, 1, 1));
        shot("g_alt3", "klar", t("0D", "bogen") + "," + t("0C", "tacho") + "," + t("05", "segment"));
        shot("g_hoch", "karten", t("0D", "tacho", 0, 0, 1, 2) + "," + t("0C", "saeule", 1, 0, 1, 2) + "," + t("05", "bogen", 2, 0, 2, 2));
    }
}

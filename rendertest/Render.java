import android.graphics.Canvas; import android.graphics.Rect;
import de.hitzler.motorwerk.Hub; import de.hitzler.motorwerk.car.GaugeRenderer;
import org.json.JSONObject; import java.awt.image.BufferedImage; import java.io.File; import javax.imageio.ImageIO;
public class Render {
    static final int W = 1540, H = 720; static final Rect AREA = new Rect(150, 0, 1540, 720); static final float DP = 1.5f;
    static void shot(String name, String auto) throws Exception {
        JSONObject cfg = new JSONObject("{\"accent\":\"" + ACC + "\",\"nightAccent\":\"#c8442f\",\"shift\":{\"on\":true,\"rpm\":3000},\"auto\":" + auto + "}");
        BufferedImage b = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        new GaugeRenderer().draw(new Canvas(b.createGraphics(), W, H), W, H, AREA, DP, cfg, 0, NIGHT);
        // Leiste von Android Auto andeuten
        java.awt.Graphics2D g = b.createGraphics(); g.setColor(new java.awt.Color(0x14, 0x14, 0x14)); g.fillRect(0, 0, 150, H);
        g.setColor(new java.awt.Color(0x33, 0x33, 0x33)); for (int i = 0; i < 4; i++) g.fillRoundRect(45, 150 + i * 120, 60, 60, 18, 18);
        ImageIO.write(b, "png", new File("out/" + name + ".png"));
    }
    static String ACC = "#e8b04b"; static boolean NIGHT = false;
    static String t(String id, String s) { return "{\"id\":\"" + id + "\",\"s\":\"" + s + "\"}"; }
    public static void main(String[] a) throws Exception {
        Hub.state = Hub.CONNECTED;
        Hub.put("0D", 87); Hub.put("0C", 2350); Hub.put("05", 91); Hub.put("KV", 6.4); Hub.put("04", 43); Hub.put("42", 14.1); Hub.put("11", 27); Hub.put("2F", 62); Hub.put("5C", 96); Hub.put("LD", 0.62); Hub.put("A4", 5);
        for (int i = 0; i < 90; i++) { Hub.pushHist("KV", 6.4 + 2.2 * Math.sin(i / 9.0) + 0.9 * Math.sin(i / 2.3)); Hub.pushHist("0C", 2350 + 900 * Math.sin(i / 11.0) + 250 * Math.sin(i / 3.1)); Hub.pushHist("LD", 0.4 + 0.5 * Math.sin(i / 7.0)); Hub.pushHist("0D", 80 + 25 * Math.sin(i / 14.0)); }
        shot("b1_raster4", "{\"perPage\":4,\"layout\":\"raster\",\"tiles\":[" + t("0D", "tacho") + "," + t("0C", "segment") + "," + t("05", "bogen") + "," + t("KV", "verlauf") + "]}");
        shot("b2_fokus4", "{\"perPage\":4,\"layout\":\"fokus\",\"tiles\":[" + t("0D", "tacho") + "," + t("0C", "balken") + "," + t("05", "zahl") + "," + t("KV", "verlauf") + "]}");
        shot("b3_einzel", "{\"perPage\":1,\"layout\":\"raster\",\"tiles\":[" + t("0C", "tacho") + "]}");
        shot("b4_zwei", "{\"perPage\":2,\"layout\":\"raster\",\"tiles\":[" + t("0D", "ring") + "," + t("0C", "verlauf") + "]}");
        shot("b5_drei", "{\"perPage\":3,\"layout\":\"raster\",\"tiles\":[" + t("0D", "bogen") + "," + t("0C", "tacho") + "," + t("05", "segment") + "]}");
        shot("b6_fokus3", "{\"perPage\":3,\"layout\":\"fokus\",\"tiles\":[" + t("0C", "segment") + "," + t("0D", "zahl") + "," + t("LD", "verlauf") + "]}");
        shot("s1_stile", "{\"perPage\":4,\"layout\":\"raster\",\"tiles\":[" + t("0C", "bogen") + "," + t("0C", "zeiger") + "," + t("0C", "balken") + "," + t("0C", "zahl") + "]}");
        shot("s2_stile", "{\"perPage\":4,\"layout\":\"raster\",\"tiles\":[" + t("0C", "tacho") + "," + t("0C", "segment") + "," + t("0C", "ring") + "," + t("0C", "verlauf") + "]}");
        Hub.put("ZH", 6.8); Hub.put("XR", 5240); Hub.put("XT", 97); Hub.put("XL", 1.12);
        shot("c1_band", "{\"perPage\":4,\"band\":true,\"layout\":\"raster\",\"tiles\":[" + t("0D", "tacho") + "," + t("0C", "tacho") + "," + t("ZH", "zahl") + "," + t("XR", "zahl") + "]}");
        Hub.put("0C", 3150);
        shot("c2_schalten", "{\"perPage\":2,\"band\":true,\"layout\":\"raster\",\"tiles\":[" + t("0C", "tacho") + "," + t("0D", "bogen") + "]}");
        Hub.put("0C", 2350); NIGHT = true;
        shot("c3_nacht", "{\"perPage\":4,\"layout\":\"fokus\",\"tiles\":[" + t("0D", "tacho") + "," + t("0C", "segment") + "," + t("XT", "zahl") + "," + t("KV", "verlauf") + "]}");
        NIGHT = false;
        shot("c4_spitzen", "{\"perPage\":4,\"layout\":\"raster\",\"tiles\":[" + t("XR", "zahl") + "," + t("XT", "zahl") + "," + t("XL", "zahl") + "," + t("ZH", "zahl") + "]}");
        Hub.put("05", 118); Hub.lastAlert = "Kühlmitteltemperatur hoch: 118 °C"; Hub.lastAlertTime = System.currentTimeMillis();
        shot("b7_warnung", "{\"perPage\":2,\"layout\":\"raster\",\"tiles\":[" + t("05", "tacho") + "," + t("0D", "bogen") + "]}");
    }
}

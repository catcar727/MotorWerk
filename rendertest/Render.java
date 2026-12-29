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
        Hub.put("5C", 104); Hub.put("0F", 31); Hub.put("LD", 0.62);
        for (int i = 0; i < 90; i++) { Hub.pushHist("05", 40 + i * 0.6 + 4 * Math.sin(i / 5.0)); Hub.pushHist("5C", 60 + 40 * Math.sin(i / 20.0) + i * 0.3); }
        shot("f1_bunt", "{\"pages\":[{\"layout\":\"raster\",\"tiles\":[" + t("05", "bogen") + "," + t("0C", "tacho") + "," + t("5C", "segment") + "," + t("04", "ring") + "]}]}");
        shot("f2_neu", "{\"pages\":[{\"layout\":\"raster\",\"tiles\":[" + t("05", "halb") + "," + t("5C", "saeule") + "," + t("0C", "block") + "]}]}");
        shot("f3_neu4", "{\"pages\":[{\"layout\":\"raster\",\"tiles\":[" + t("0D", "halb") + "," + t("05", "saeule") + "," + t("LD", "block") + "," + t("05", "verlauf") + "]}]}");
        shot("f4_fokus", "{\"pages\":[{\"layout\":\"fokus\",\"tiles\":[" + t("0C", "tacho") + "," + t("05", "balken") + "," + t("5C", "zeiger") + "," + t("04", "block") + "]}]}");
        shot("f5_einzel", "{\"pages\":[{\"layout\":\"raster\",\"tiles\":[" + t("05", "halb") + "]}]}");
        NIGHT = true; shot("f6_nacht", "{\"pages\":[{\"layout\":\"raster\",\"tiles\":[" + t("05", "bogen") + "," + t("0C", "tacho") + "," + t("5C", "saeule") + "," + t("04", "block") + "]}]}"); NIGHT = false;
        Hub.put("05", 38); shot("f7_kalt", "{\"pages\":[{\"layout\":\"raster\",\"tiles\":[" + t("05", "bogen") + "," + t("05", "saeule") + "]}]}"); Hub.put("05", 91);
        Hub.put("05", 118); Hub.lastAlert = "Kühlmitteltemperatur hoch: 118 °C"; Hub.lastAlertTime = System.currentTimeMillis();
        shot("b7_warnung", "{\"pages\":[{\"layout\":\"raster\",\"tiles\":[" + t("05", "tacho") + "," + t("0D", "bogen") + "]}]}");
    }
}

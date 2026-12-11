import android.graphics.Canvas; import android.graphics.Rect;
import de.hitzler.motorwerk.Hub; import de.hitzler.motorwerk.Prefs; import de.hitzler.motorwerk.car.GaugeRenderer;
import org.json.JSONObject; import java.awt.image.BufferedImage; import java.io.File; import javax.imageio.ImageIO;
public class Render {
    static void shot(String name, int w, int h, Rect area, float dp, JSONObject cfg, int page) throws Exception {
        BufferedImage b = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        new GaugeRenderer().draw(new Canvas(b.createGraphics(), w, h), w, h, area, dp, cfg, page);
        ImageIO.write(b, "png", new File("out/" + name + ".png"));
    }
    public static void main(String[] a) throws Exception {
        Hub.state = Hub.CONNECTED;
        Hub.put("0D", 87); Hub.put("0C", 2350); Hub.put("05", 91); Hub.put("KV", 6.4); Hub.put("04", 43); Hub.put("42", 14.1); Hub.put("11", 27); Hub.put("2F", 62);
        JSONObject cfg = new JSONObject(Prefs.DEFAULT_CFG);
        shot("auto_4_p1", 1280, 720, new Rect(150, 0, 1280, 720), 1.5f, cfg, 0);
        shot("auto_4_p2", 1280, 720, new Rect(150, 0, 1280, 720), 1.5f, cfg, 1);
        cfg.put("perPage", 6); shot("auto_6_wide", 1920, 720, new Rect(0, 0, 1920, 620), 1.5f, cfg, 0);
        cfg.put("perPage", 3); shot("auto_3_small", 800, 480, null, 1.0f, cfg, 0);
        cfg.put("perPage", 4); cfg.put("accent", "#5aa9e6");
        Hub.put("05", 118); Hub.lastAlert = "Kühlmitteltemperatur hoch: 118 °C"; Hub.lastAlertTime = System.currentTimeMillis();
        shot("auto_warn", 1280, 720, new Rect(150, 0, 1280, 720), 1.5f, cfg, 0);
        Hub.lastAlertTime = 0; Hub.state = Hub.OFF; shot("auto_off", 1280, 720, new Rect(150, 0, 1280, 720), 1.5f, cfg, 0);
    }
}

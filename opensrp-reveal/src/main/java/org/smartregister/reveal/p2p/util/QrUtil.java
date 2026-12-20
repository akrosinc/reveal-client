package org.smartregister.reveal.p2p.util;

import android.graphics.Bitmap;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.journeyapps.barcodescanner.BarcodeEncoder;

import org.json.JSONException;
import org.json.JSONObject;

public final class QrUtil {

    private QrUtil() {
    }

    public static String btPayload(String deviceName, String uuid) {
        try {
            JSONObject obj = new JSONObject();
            obj.put("t", "bt");
            obj.put("n", deviceName);
            obj.put("u", uuid);
            return obj.toString();
        } catch (JSONException e) {
            throw new RuntimeException(e);
        }
    }

    public static String hotspotPayload(String ssid, String pass, int port) {
        try {
            JSONObject obj = new JSONObject();
            obj.put("t", "hs");
            obj.put("s", ssid);
            obj.put("p", pass);
            obj.put("port", port);
            return obj.toString();
        } catch (JSONException e) {
            throw new RuntimeException(e);
        }
    }

    public static Bitmap bitmap(String content) throws WriterException {
        return bitmap(content, 800);
    }

    public static Bitmap bitmap(String content, int sizePx) throws WriterException {
        return new BarcodeEncoder().encodeBitmap(content, BarcodeFormat.QR_CODE, sizePx, sizePx);
    }
}

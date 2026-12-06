package com.example.wifidashboard;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Base64;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.CookieHandler;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    private static final String OPENAPI = "https://openapi.gdssly.cn/prodapi";

    private EditText etRecharge;
    private EditText etRouter;
    private EditText etRouterUser;
    private EditText etRouterPass;
    private TextView tvStatus;
    private TextView tvResult;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        etRecharge = findViewById(R.id.etRecharge);
        etRouter = findViewById(R.id.etRouter);
        etRouterUser = findViewById(R.id.etRouterUser);
        etRouterPass = findViewById(R.id.etRouterPass);
        tvStatus = findViewById(R.id.tvStatus);
        tvResult = findViewById(R.id.tvResult);

        Button btnRefresh = findViewById(R.id.btnRefresh);
        btnRefresh.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                load();
            }
        });

        CookieHandler.setDefault(new CookieManager(null, CookiePolicy.ACCEPT_ALL));
    }

    private void load() {
        final String recharge = etRecharge.getText().toString().trim();
        String base = etRouter.getText().toString().trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        final String routerBase = base;
        final String user = etRouterUser.getText().toString().trim();
        final String pass = etRouterPass.getText().toString();

        if (TextUtils.isEmpty(recharge)) {
            tvStatus.setText("请输入充值号");
            return;
        }
        if (TextUtils.isEmpty(routerBase)) {
            tvStatus.setText("请输入路由器地址");
            return;
        }

        tvStatus.setText("正在加载...");
        tvResult.setText("");

        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final String report = buildReport(recharge, routerBase, user, pass);
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            tvResult.setText(report);
                            tvStatus.setText("完成（只读，未修改任何设置）");
                        }
                    });
                } catch (final Exception e) {
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            tvStatus.setText("加载失败：" + e.getMessage());
                            tvResult.setText("请检查充值号、路由器地址和登录凭据。\n\n错误详情：" + e.getMessage());
                        }
                    });
                }
            }
        });
    }

    private String buildReport(String recharge, String routerBase, String user, String pass) throws Exception {
        StringBuilder sb = new StringBuilder();
        sb.append(loadProvider(recharge));
        sb.append("\n\n");
        sb.append(loadRouter(routerBase, user, pass));
        return sb.toString();
    }

    private String loadProvider(String recharge) throws Exception {
        StringBuilder sb = new StringBuilder("【服务商数据】\n");

        String iccidUrl = OPENAPI + "/iotcard/iottt/miniprogram/getIccid?iccid=" + enc(recharge);
        JSONObject r = new JSONObject(httpGet(iccidUrl, null));
        if (!r.optBoolean("success", false)) {
            throw new Exception("充值号查询失败：" + r.optString("message"));
        }
        String iccid = r.optString("result");
        field(sb, "充值号", recharge);
        field(sb, "ICCID", iccid);

        String diagUrl = OPENAPI + "/iotcard/iottt/miniprogram/Connectiondiagnosis?iccid=" + enc(iccid);
        JSONObject diag = new JSONObject(httpGet(diagUrl, null));
        JSONArray arr = diag.optJSONArray("result");
        if (arr != null && arr.length() > 0) {
            JSONObject c = arr.getJSONObject(0);
            jfield(sb, c, "卡状态", "iscardtype");
            jfield(sb, c, "套餐名称", "packageName");
            jfield(sb, c, "有效期至", "expirationtime");
            jfield(sb, c, "流量字段 flow", "flow");
            jfield(sb, c, "总量字段 totalflow", "totalflow");
            jfield(sb, c, "剩余字段 surplusflow", "surplusflow");
            jfield(sb, c, "百分比 percentage", "percentage");
            jfield(sb, c, "激活时间", "actime");
            jfield(sb, c, "运营商通道", "aisleOperator");
            jfield(sb, c, "平台实名", "platformrealname");
            jfield(sb, c, "官方实名", "officialrealname");
            jfield(sb, c, "设备号", "imei");
            jfield(sb, c, "账号名", "username");
        }

        String eqUrl = OPENAPI + "/iotcard/iot/dockingEquipment/equipmentInfo?imei=" + enc(recharge);
        JSONObject eqResp = new JSONObject(httpGet(eqUrl, null));
        JSONObject eq = eqResp.optJSONObject("result");
        if (eq != null) {
            sb.append("\n-- 设备信息 --\n");
            jfield(sb, eq, "WiFi 名称", "ssidName");
            jfield(sb, eq, "MAC", "mac");
            jfield(sb, eq, "固件版本", "version");
            jfield(sb, eq, "信号强度", "signalStrength");
            jfield(sb, eq, "连接数", "connCnt");
            jfield(sb, eq, "剩余电量", "remainPwr");
            jfield(sb, eq, "双卡", "dualsim");
            jfield(sb, eq, "当前频段", "currband");
            jfield(sb, eq, "厂商", "producer");
        }
        return sb.toString();
    }

    private String loadRouter(String routerBase, String user, String pass) throws Exception {
        StringBuilder sb = new StringBuilder("【路由器状态（只读）】\n");

        CookieManager cm = (CookieManager) CookieHandler.getDefault();
        if (cm != null) {
            cm.getCookieStore().removeAll();
        }

        String basic = "Basic " + Base64.encodeToString(
                (user + ":" + pass).getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
        String loginBody = httpGet(routerBase + "/api/login", basic);
        JSONObject login = new JSONObject(loginBody);
        String loggedUser = login.optString("user");
        if (TextUtils.isEmpty(loggedUser)) {
            throw new Exception("路由器登录失败：" + loginBody);
        }
        field(sb, "登录用户", loggedUser);

        String body = httpGet(routerBase + "/api/devsettings/get", null);
        JSONObject d = new JSONObject(body);

        jfield(sb, d, "设备名称", "devName");
        jfield(sb, d, "信号强度", "sglStrgth");
        jfield(sb, d, "RSRP", "sglRsrp");
        jfield(sb, d, "RSRQ", "sglRsrq");
        jfield(sb, d, "SIM 状态", "simStatus");
        jfield(sb, d, "运营商代码", "operator");
        jfield(sb, d, "频段", "bandInfo");
        jfield(sb, d, "WAN IPv4", "ipv4Addr");
        jfield(sb, d, "WAN IPv6", "ipv6Addr");
        jfield(sb, d, "IMEI", "imei");
        jfield(sb, d, "IMSI", "imsi");
        jfield(sb, d, "ICCID", "iccid");
        jfield(sb, d, "SN", "sn");
        jfield(sb, d, "MAC", "mac");
        Object wifi = d.opt("wifiEnable");
        if (wifi != null) {
            field(sb, "WiFi 状态", "1".equals(String.valueOf(wifi)) ? "已启用" : "已关闭");
        }
        jfield(sb, d, "软件版本", "swVersion");
        jfield(sb, d, "电量", "batPercent");
        Object uptime = d.opt("uptimeSecs");
        if (uptime != null) {
            field(sb, "运行时间", formatUptime(uptime));
        }
        return sb.toString();
    }

    private static String httpGet(String urlString, String authHeader) throws Exception {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlString).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(10000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "WifiDashboard/1.0");
            if (!TextUtils.isEmpty(authHeader)) {
                conn.setRequestProperty("Authorization", authHeader);
            }
            int code = conn.getResponseCode();
            InputStream in = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            String body = readAll(in);
            if (code < 200 || code >= 300) {
                throw new Exception("HTTP " + code + " " + urlString + " -> " + body);
            }
            return body;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static String readAll(InputStream in) throws IOException {
        if (in == null) {
            return "";
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) != -1) {
            out.write(buf, 0, n);
        }
        in.close();
        return out.toString("UTF-8");
    }

    private static String enc(String value) throws Exception {
        return URLEncoder.encode(value, "UTF-8");
    }

    private static void field(StringBuilder sb, String label, Object value) {
        if (value == null) {
            return;
        }
        String v = String.valueOf(value);
        if (v.length() == 0 || "null".equals(v)) {
            return;
        }
        sb.append(label).append("：").append(v).append('\n');
    }

    private static void jfield(StringBuilder sb, JSONObject o, String label, String key) {
        Object v = o.opt(key);
        if (v != null && !JSONObject.NULL.equals(v)) {
            field(sb, label, v);
        }
    }

    private static String formatUptime(Object value) {
        try {
            long sec = Long.parseLong(String.valueOf(value));
            long days = sec / 86400;
            long hours = (sec % 86400) / 3600;
            long minutes = (sec % 3600) / 60;
            return days + "天 " + hours + "小时 " + minutes + "分";
        } catch (Exception e) {
            return String.valueOf(value);
        }
    }
}

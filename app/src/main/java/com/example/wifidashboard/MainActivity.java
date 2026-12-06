package com.example.wifidashboard;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Base64;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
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
    private EditText etSsid;
    private EditText etWifiPwd;
    private EditText etSecurity;
    private EditText etChannel;
    private EditText etBandType;
    private EditText etMaxConn;
    private EditText etAcs;
    private TextView tvStatus;
    private TextView tvResult;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    // 当前会话的路由器地址与 Basic 头（登录一次，后续复用 Cookie）
    private String sessionBase;
    private String sessionAuth;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        etRecharge = findViewById(R.id.etRecharge);
        etRouter = findViewById(R.id.etRouter);
        etRouterUser = findViewById(R.id.etRouterUser);
        etRouterPass = findViewById(R.id.etRouterPass);
        etSsid = findViewById(R.id.etSsid);
        etWifiPwd = findViewById(R.id.etWifiPwd);
        etSecurity = findViewById(R.id.etSecurity);
        etChannel = findViewById(R.id.etChannel);
        etBandType = findViewById(R.id.etBandType);
        etMaxConn = findViewById(R.id.etMaxConn);
        etAcs = findViewById(R.id.etAcs);
        tvStatus = findViewById(R.id.tvStatus);
        tvResult = findViewById(R.id.tvResult);

        CookieHandler.setDefault(new CookieManager(null, CookiePolicy.ACCEPT_ALL));

        click(R.id.btnRefresh, new Runnable() { public void run() { refreshStatus(); } });
        click(R.id.btnLoadWifi, new Runnable() { public void run() { loadWifiConfig(); } });
        click(R.id.btnApplyWifiConfig, new Runnable() { public void run() {
            final String ssid = txt(etSsid);
            final String pwd = etWifiPwd.getText().toString();
            final String sec = txt(etSecurity);
            if (TextUtils.isEmpty(ssid)) { toast("请输入 WiFi 名称"); return; }
            if (TextUtils.isEmpty(sec)) { toast("请输入加密方式"); return; }
            confirm("保存 WiFi 配置",
                    "将 WiFi 名称改为「" + ssid + "」，密码改为所填内容，加密方式 " + sec +
                            "？\n\n保存后 WiFi 会重启，当前连接将短暂断开。",
                    new Runnable() { public void run() {
                        try {
                            JSONObject body = new JSONObject();
                            body.put("ssid", ssid);
                            body.put("wifiPwd", pwd);
                            body.put("wifiSec", Integer.parseInt(sec));
                            String r = postJson("/api/wificonfig/set", body);
                            boolean ok = isStatusTrue(r);
                            if (ok) { postJson("/api/wifisettings/restart", new JSONObject()); }
                            done("保存 WiFi 配置", r + (ok ? "\n（已触发 WiFi 重启）" : ""));
                        } catch (Exception e) { fail(e); }
                    }});
        }});
        click(R.id.btnWifiOn, new Runnable() { public void run() {
            confirm("开启 WiFi", "确定开启 WiFi？", onoffTask(1));
        }});
        click(R.id.btnWifiOff, new Runnable() { public void run() {
            confirm("关闭 WiFi", "确定关闭 WiFi？关闭后手机会失去与路由器的连接，App 将无法再操作，需手动重新连接该 WiFi。", onoffTask(0));
        }});
        click(R.id.btnHideSsid, new Runnable() { public void run() {
            confirm("隐藏 SSID", "确定隐藏 WiFi 名称（SSID）？保存后 WiFi 会重启。", hiddenTask(1));
        }});
        click(R.id.btnShowSsid, new Runnable() { public void run() {
            confirm("显示 SSID", "确定显示 WiFi 名称（SSID）？保存后 WiFi 会重启。", hiddenTask(0));
        }});
        click(R.id.btnApplyChannel, new Runnable() { public void run() {
            final String v = txt(etChannel);
            if (TextUtils.isEmpty(v)) { toast("请输入信道"); return; }
            confirm("应用信道", "将 WiFi 信道设为 " + v + "？保存后 WiFi 会重启。", simpleNumTask("/api/wifisettings/channel", "channel", v, true));
        }});
        click(R.id.btnApplyBand, new Runnable() { public void run() {
            final String v = txt(etBandType);
            if (TextUtils.isEmpty(v)) { toast("请输入频段"); return; }
            confirm("应用频段", "将频段 bandType 设为 " + v + "？保存后 WiFi 会重启。", simpleNumTask("/api/wifisettings/bandtype", "bandType", v, true));
        }});
        click(R.id.btnApplyMaxConn, new Runnable() { public void run() {
            final String v = txt(etMaxConn);
            if (TextUtils.isEmpty(v)) { toast("请输入最大连接数"); return; }
            confirm("应用最大连接数", "将最大连接数设为 " + v + "？保存后 WiFi 会重启。", simpleNumTask("/api/wifisettings/maxconnnum", "maxconnnum", v, true));
        }});
        click(R.id.btnApplyAcs, new Runnable() { public void run() {
            final String v = txt(etAcs);
            if (TextUtils.isEmpty(v)) { toast("请输入 ACS"); return; }
            confirm("应用 ACS", "将 ACS 设为 " + v + "？保存后 WiFi 会重启。", simpleNumTask("/api/wifiacs/set", "wifiacs", v, true));
        }});
        click(R.id.btnReboot, new Runnable() { public void run() {
            confirm("重启设备", "确定重启随身 WiFi？设备重启期间 WiFi 会断开，App 需等它重新上线后才能继续使用。", deviceTask(1));
        }});
        click(R.id.btnPowerOff, new Runnable() { public void run() {
            confirm("关机", "确定关闭设备电源？关机后需物理按键重新开机，App 将无法连接。", deviceTask(2));
        }});
        click(R.id.btnFactoryReset, new Runnable() { public void run() {
            confirm("恢复出厂设置", "⚠️ 这会清除所有配置（WiFi 名称/密码、APN、实名等），且无法撤销！\n\n确定继续吗？", deviceTask(3));
        }});
    }

    private void click(int id, final Runnable r) {
        findViewById(id).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { r.run(); }
        });
    }

    private String txt(EditText e) { return e.getText().toString().trim(); }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    private void confirm(String title, String msg, final Runnable yes) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(msg)
                .setPositiveButton("确认", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int which) { yes.run(); }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    // ---------- 只读刷新 ----------
    private void refreshStatus() {
        final String recharge = txt(etRecharge);
        final String base = normalizeBase(txt(etRouter));
        final String user = txt(etRouterUser);
        final String pass = etRouterPass.getText().toString();
        if (TextUtils.isEmpty(recharge)) { toast("请输入充值号"); return; }
        if (TextUtils.isEmpty(base)) { toast("请输入路由器地址"); return; }
        tvStatus.setText("正在加载...");
        tvResult.setText("");
        executor.execute(new Runnable() { @Override public void run() {
            try {
                sessionBase = base;
                sessionAuth = basic(user, pass);
                final String report = buildReport(recharge, base, sessionAuth);
                main.post(new Runnable() { @Override public void run() {
                    tvResult.setText(report);
                    tvStatus.setText("完成（状态查询为只读）");
                }});
            } catch (final Exception e) { fail(e); }
        }});
    }

    private String buildReport(String recharge, String routerBase, String auth) throws Exception {
        StringBuilder sb = new StringBuilder();
        sb.append(loadProvider(recharge));
        sb.append("\n\n");
        sb.append(loadRouter(routerBase, auth));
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
        }
        return sb.toString();
    }

    private String loadRouter(String routerBase, String auth) throws Exception {
        StringBuilder sb = new StringBuilder("【路由器状态（只读）】\n");
        String loggedUser = login(routerBase, auth);
        field(sb, "登录用户", loggedUser);
        JSONObject d = new JSONObject(httpGet(routerBase + "/api/devsettings/get", null));
        jfield(sb, d, "设备名称", "devName");
        jfield(sb, d, "信号强度", "sglStrgth");
        jfield(sb, d, "SIM 状态", "simStatus");
        jfield(sb, d, "运营商代码", "operator");
        jfield(sb, d, "WAN IPv4", "ipv4Addr");
        jfield(sb, d, "IMEI", "imei");
        jfield(sb, d, "SN", "sn");
        jfield(sb, d, "MAC", "mac");
        jfield(sb, d, "软件版本", "swVersion");
        jfield(sb, d, "电量", "batPercent");
        Object uptime = d.opt("uptimeSecs");
        if (uptime != null) { field(sb, "运行时间", formatUptime(uptime)); }
        return sb.toString();
    }

    // ---------- 读取 WiFi 配置填入表单 ----------
    private void loadWifiConfig() {
        final String base = normalizeBase(txt(etRouter));
        final String user = txt(etRouterUser);
        final String pass = etRouterPass.getText().toString();
        if (TextUtils.isEmpty(base)) { toast("请输入路由器地址"); return; }
        tvStatus.setText("正在读取 WiFi 配置...");
        executor.execute(new Runnable() { @Override public void run() {
            try {
                sessionBase = base;
                sessionAuth = basic(user, pass);
                login(base, sessionAuth);
                final JSONObject w = new JSONObject(httpGet(base + "/api/wifisettings/get", null));
                String pretty;
                try { pretty = w.toString(2); }
                catch (Exception e) { pretty = w.toString(); }
                final String wifiJson = pretty;
                main.post(new Runnable() { @Override public void run() {
                    etSsid.setText(String.valueOf(w.opt("devName")));
                    etWifiPwd.setText(String.valueOf(w.opt("password")));
                    etSecurity.setText(String.valueOf(w.opt("security")));
                    etChannel.setText(String.valueOf(w.opt("wifiChannel")));
                    etBandType.setText(String.valueOf(w.opt("bandType")));
                    etMaxConn.setText(String.valueOf(w.opt("maxConnNum")));
                    tvStatus.setText("已读取 WiFi 配置（可修改后保存）");
                    tvResult.setText(wifiJson);
                }});
                try {
                    JSONObject acs = new JSONObject(httpGet(base + "/api/wifiacs/get", null));
                    main.post(new Runnable() { @Override public void run() {
                        etAcs.setText(String.valueOf(acs.opt("wifiacs")));
                    }});
                } catch (Exception ignored) { }
            } catch (final Exception e) { fail(e); }
        }});
    }

    // ---------- 写操作任务工厂 ----------
    private Runnable onoffTask(final int onoff) {
        return new Runnable() { @Override public void run() {
            try {
                JSONObject body = new JSONObject(); body.put("onoff", onoff);
                done(onoff == 1 ? "开启 WiFi" : "关闭 WiFi", postJson("/api/wifisettings/onoff", body));
            } catch (Exception e) { fail(e); }
        }};
    }

    private Runnable hiddenTask(final int hidden) {
        return new Runnable() { @Override public void run() {
            try {
                JSONObject body = new JSONObject(); body.put("hidden", hidden);
                String r = postJson("/api/wifisettings/hidden", body);
                boolean ok = isStatusTrue(r);
                if (ok) { postJson("/api/wifisettings/restart", new JSONObject()); }
                done(hidden == 1 ? "隐藏 SSID" : "显示 SSID", r + (ok ? "\n（已触发 WiFi 重启）" : ""));
            } catch (Exception e) { fail(e); }
        }};
    }

    private Runnable simpleNumTask(final String path, final String key, final String value, final boolean restart) {
        return new Runnable() { @Override public void run() {
            try {
                JSONObject body = new JSONObject(); body.put(key, Integer.parseInt(value));
                String r = postJson(path, body);
                boolean ok = isStatusTrue(r);
                if (ok && restart) { postJson("/api/wifisettings/restart", new JSONObject()); }
                done("应用设置", path + " " + key + "=" + value + "\n" + r + (ok && restart ? "\n（已触发 WiFi 重启）" : ""));
            } catch (Exception e) { fail(e); }
        }};
    }

    private Runnable deviceTask(final int flag) {
        return new Runnable() { @Override public void run() {
            try {
                JSONObject body = new JSONObject(); body.put("devCtrl", flag);
                String name = flag == 1 ? "重启设备" : (flag == 2 ? "关机" : "恢复出厂设置");
                done(name, postJson("/api/device/control", body));
            } catch (Exception e) { fail(e); }
        }};
    }

    // ---------- 网络基础 ----------
    private String login(String base, String auth) throws Exception {
        String body = httpGet(base + "/api/login", auth);
        JSONObject o = new JSONObject(body);
        String user = o.optString("user");
        if (TextUtils.isEmpty(user)) { throw new Exception("路由器登录失败：" + body); }
        return user;
    }

    /** 确保已登录（复用会话 Cookie），然后 POST JSON。 */
    private String postJson(String path, JSONObject body) throws Exception {
        String base = sessionBase;
        String auth = sessionAuth;
        if (TextUtils.isEmpty(base) || TextUtils.isEmpty(auth)) {
            base = normalizeBase(txt(etRouter));
            auth = basic(txt(etRouterUser), etRouterPass.getText().toString());
            sessionBase = base;
            sessionAuth = auth;
        }
        // 每次写操作前确认登录态（Cookie 失效时自动重新登录）
        login(base, auth);
        return httpPost(base + path, body);
    }

    private boolean isStatusTrue(String json) {
        try { return new JSONObject(json).optBoolean("status", false); }
        catch (Exception e) { return false; }
    }

    private String httpPost(String urlString, JSONObject body) throws Exception {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlString).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(10000);
            conn.setRequestProperty("User-Agent", "WifiDashboard/1.1");
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setDoOutput(true);
            byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
            OutputStream os = conn.getOutputStream();
            os.write(bytes);
            os.flush();
            os.close();
            int code = conn.getResponseCode();
            InputStream in = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            String result = readAll(in);
            if (code < 200 || code >= 300) { throw new Exception("HTTP " + code + " " + result); }
            return result;
        } finally {
            if (conn != null) { conn.disconnect(); }
        }
    }

    private static String httpGet(String urlString, String authHeader) throws Exception {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlString).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(10000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "WifiDashboard/1.1");
            if (!TextUtils.isEmpty(authHeader)) { conn.setRequestProperty("Authorization", authHeader); }
            int code = conn.getResponseCode();
            InputStream in = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            String body = readAll(in);
            if (code < 200 || code >= 300) { throw new Exception("HTTP " + code + " " + urlString + " -> " + body); }
            return body;
        } finally {
            if (conn != null) { conn.disconnect(); }
        }
    }

    private static String readAll(InputStream in) throws IOException {
        if (in == null) { return ""; }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) != -1) { out.write(buf, 0, n); }
        in.close();
        return out.toString("UTF-8");
    }

    private static String basic(String user, String pass) {
        return "Basic " + Base64.encodeToString(
                (user + ":" + pass).getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
    }

    private static String normalizeBase(String base) {
        while (base.endsWith("/")) { base = base.substring(0, base.length() - 1); }
        return base;
    }

    private static String enc(String value) throws Exception {
        return URLEncoder.encode(value, "UTF-8");
    }

    private static void field(StringBuilder sb, String label, Object value) {
        if (value == null) { return; }
        String v = String.valueOf(value);
        if (v.length() == 0 || "null".equals(v)) { return; }
        sb.append(label).append("：").append(v).append('\n');
    }

    private static void jfield(StringBuilder sb, JSONObject o, String label, String key) {
        Object v = o.opt(key);
        if (v != null && !JSONObject.NULL.equals(v)) { field(sb, label, v); }
    }

    private static String formatUptime(Object value) {
        try {
            long sec = Long.parseLong(String.valueOf(value));
            long days = sec / 86400;
            long hours = (sec % 86400) / 3600;
            long minutes = (sec % 3600) / 60;
            return days + "天 " + hours + "小时 " + minutes + "分";
        } catch (Exception e) { return String.valueOf(value); }
    }

    private void done(final String title, final String result) {
        main.post(new Runnable() { @Override public void run() {
            tvStatus.setText(title + "：完成");
            tvResult.setText(result);
            Toast.makeText(MainActivity.this, title + " 已执行", Toast.LENGTH_SHORT).show();
        }});
    }

    private void fail(final Exception e) {
        main.post(new Runnable() { @Override public void run() {
            String msg = e.getMessage() == null ? e.toString() : e.getMessage();
            tvStatus.setText("失败：" + msg);
            tvResult.setText("操作失败，请检查路由器地址、登录凭据，或手机是否仍连着该 WiFi。\n\n错误详情：" + msg);
        }});
    }
}

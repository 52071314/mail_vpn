package com.example.npc.mail_vpn;

import android.content.Intent;
import android.net.VpnService;
import android.os.Build;
import android.os.Bundle;
import android.support.annotation.RequiresApi;
import android.support.v7.app.AppCompatActivity;
import android.util.Base64;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

public class MainActivity extends AppCompatActivity {

    public static EditText et_ipv6, et_port;
    private EditText et_qq_email, et_qq_authcode;
    public static TextView tv_log;
    private Button btn_read_mail;

    // 配置文件
    private static final String CONFIG_FILE = "mail_config.txt";

    // 账号、授权码
    public static String mailAccount = "";
    public static String mailAuthCode = "";

    // 双日志开关
    public static boolean logMailEnable = true;
    public static boolean logVpnEnable = true;
    //密码显示开关
    private CheckBox cb_show_pwd;
    // 控件
    private CheckBox cb_mail_log;
    private CheckBox cb_vpn_log;
    private Button btn_save_config;
    private Button btn_clear;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        et_ipv6 = findViewById(R.id.et_ipv6);
        et_port = findViewById(R.id.et_port);
        tv_log = findViewById(R.id.tv_log);
        et_qq_email = findViewById(R.id.et_qq_email);
        et_qq_authcode = findViewById(R.id.et_qq_authcode);
        btn_read_mail = findViewById(R.id.btn_read_mail);

        Button btn_connect = findViewById(R.id.btn_connect);
        Button btn_test = findViewById(R.id.btn_test);
        btn_clear = findViewById(R.id.log_clear);
        cb_mail_log = findViewById(R.id.cb_mail_log);
        cb_vpn_log = findViewById(R.id.cb_vpn_log);
        btn_save_config = findViewById(R.id.btn_save_config);
        // 启动加载配置
        loadConfig();
        cb_show_pwd = findViewById(R.id.cb_show_pwd);

        cb_show_pwd.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                // 显示明文
                et_qq_authcode.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
            } else {
                // 隐藏密码
                et_qq_authcode.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
            }
            // 光标移到末尾，防止错乱
            et_qq_authcode.setSelection(et_qq_authcode.getText().length());
        });
        cb_mail_log.setOnClickListener(v -> {
            logMailEnable = cb_mail_log.isChecked();
        });
        cb_vpn_log.setOnClickListener(v -> {
            logVpnEnable = cb_vpn_log.isChecked();
        });
// 保存按钮点击
        btn_save_config.setOnClickListener(v -> {
            // 先读取复选框当前状态
            logMailEnable = cb_mail_log.isChecked();
            logVpnEnable = cb_vpn_log.isChecked();
            // 保存到文件
            saveCurrentConfig();
            Toast.makeText(MainActivity.this, "配置已保存", Toast.LENGTH_SHORT).show();
        });
        btn_clear.setOnClickListener(v -> {
                    tv_log.setText("");
                }
        );
        btn_connect.setOnClickListener(v -> {
            Intent intent = VpnService.prepare(MainActivity.this);
            if (intent != null) startActivityForResult(intent, 100);
            else startVpn();
        });

        btn_test.setOnClickListener(v -> {
            if (MyVpnService.instance == null)
                Toast.makeText(this, "请先连接VPN", Toast.LENGTH_SHORT).show();
            else MyVpnService.testConnection();
        });

        btn_read_mail.setOnClickListener(v -> {
            String account = et_qq_email.getText().toString().trim();
            String auth = et_qq_authcode.getText().toString().trim();
            if (account.isEmpty() || auth.isEmpty()) {
                Toast.makeText(this, "请填邮箱和授权码", Toast.LENGTH_SHORT).show();
                return;
            }
            readMail(account, auth);
        });
    }

    // ==============================================
// 工具方法：把中文标题 → 转成 QQ 邮箱标题的 BASE64 格式
// 输入：pve ip地址
// 输出：=?utf-8?b?cHZlIGlw5Zyw5Z2A?=
// ==============================================
    private String encodeMailSubject(String text) {
        try {
            byte[] bytes = text.getBytes("UTF-8");
            String base64 = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP);
            return base64;
//            return "=?utf-8?b?" + base64 + "?=";
        } catch (Exception e) {
            return "";
        }
    }

//    @RequiresApi(api = Build.VERSION_CODES.KITKAT)
    private void readMail(String email, String authCode) {
        new Thread(() -> {
            try {
                SSLSocketFactory factory = (SSLSocketFactory) SSLSocketFactory.getDefault();
                SSLSocket socket = (SSLSocket) factory.createSocket("imap.qq.com", 993);
                BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
                OutputStreamWriter out = new OutputStreamWriter(socket.getOutputStream());

                String line;

                // 1. 读欢迎
                while ((line = in.readLine()) != null) {
                    if (line.startsWith("* OK")) break;
                }
                String yourTitle = "pve ip地址";

// 自动转成邮箱能识别的编码
                String base64Title = encodeMailSubject(yourTitle);

// 输出：=?utf-8?b?cHZlIGlw5Zyw5Z2A?=
                logMail("BASE64标题：" + base64Title);
                // 2. 登录

                out.write("a1 LOGIN " + email + " " + authCode + "\r\n");
                out.flush();
                while ((line = in.readLine()) != null) {
                    if (line.startsWith("a1")) break;
                }
                logMail("登录成功");

                // 3. 打开收件箱
                out.write("a2 SELECT INBOX\r\n");
                out.flush();
                while ((line = in.readLine()) != null) {
                    if (line.startsWith("a2")) break;
                }

                // 4. 搜索所有邮件 → 拿ID列表
                // 搜索这句就对了！
//                out.write("a3 SEARCH SUBJECT " + base64Title + "\r\n");
                out.write("a3 UID SEARCH CHARSET UTF-8 SUBJECT {"+yourTitle+"}\r\n");
                out.flush();

                String searchLine = "";
                while ((line = in.readLine()) != null) {
                    logMail(line);
                    if (line.startsWith("* SEARCH")) {
                        searchLine = line;
                        break;
                    }
                    if (line.startsWith("a3")) break;
                }

                // ======================
                // 正确解析最新邮件ID
                // ======================
                String[] parts = searchLine.split(" ");
                String mailId = parts[parts.length - 1];
                logMail("正确邮件ID：" + mailId);
                while ((line = in.readLine()) != null) {
                    logMail(line);
                    if (line.startsWith("completed")) {
                        searchLine = line;
                        break;
                    }
                    if (line.startsWith("a3")) break;
                }
                // 5. 读取邮件内容UID FETCH <uid> BODY[]
                String cmd = "a4 UID FETCH " + mailId + " BODY[TEXT]\r\n";
                logMail("cmd:"+cmd);
                out.write(cmd);
                out.flush();


                StringBuilder content = new StringBuilder();
                while ((line = in.readLine()) != null) {
                    content.append(line).append("\n");
//                    logMail(line);
                    if (line.startsWith("a4")) break;
                }

                logMail("======================");
                logMail("邮件内容：");
                logMail(content.toString());

                // 6. 退出
                out.write("a5 LOGOUT\r\n");
                String ipv6 = extractIPv6FromImapResponse(content.toString());
                logMail("ipv6:"+ipv6);
                out.flush();
                socket.close();
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                    et_ipv6.setText(ipv6);
                });
            } catch (Exception e) {
                logMail("错误：" + e.getMessage());
            }
        }).start();
    }
    @RequiresApi(api = Build.VERSION_CODES.KITKAT)
    public static String extractIPv6FromImapResponse(String response) {
        // 按行分割
        String[] lines = response.split("\\r?\\n");

        StringBuilder base64Data = new StringBuilder();
        boolean inBody = false;

        for (String line : lines) {
            // 找到包含 BODY[TEXT] { 的行
            if (line.contains("BODY[TEXT] {") && line.contains("FETCH")) {
                inBody = true;
                continue;
            }
            // 遇到单独的 ")" 结束
            if (inBody && line.trim().equals(")")) {
                break;
            }
            // 收集非空、不包含 FETCH 的行（即 base64 数据）
            if (inBody && !line.trim().isEmpty() && !line.contains("FETCH")) {
                base64Data.append(line.trim());
            }
        }

        String base64 = base64Data.toString();
        if (base64.isEmpty()) return null;

        // Base64 解码
        byte[] decoded;
        try {
            decoded = Base64.decode(base64, Base64.DEFAULT);
        } catch (IllegalArgumentException e) {
            // 不是有效 Base64，尝试正则从原文提取 IPv6
            return extractIPv6WithRegex(response);
        }

        String decodedStr = new String(decoded, java.nio.charset.StandardCharsets.UTF_8);

        // 如果解码结果看起来不像是纯 IPv6，再用正则精提取
        if (isValidIPv6(decodedStr)) {
            return decodedStr;
        } else {
            return extractIPv6WithRegex(decodedStr);
        }
    }
    private void loadConfig() {
        File file = new File(getFilesDir(), CONFIG_FILE);
        if (!file.exists()) {
            saveDefaultConfig();
            return;
        }
        try {
            BufferedReader br = new BufferedReader(new FileReader(file));
            String account = br.readLine();
            String auth = br.readLine();
            String mailLogSw = br.readLine();
            String vpnLogSw = br.readLine();
            br.close();

            mailAccount = (account == null) ? "" : account;
            mailAuthCode = (auth == null) ? "" : auth;
            logMailEnable = "1".equals(mailLogSw);
            logVpnEnable = "1".equals(vpnLogSw);

            // 回填输入框 + 复选框
            runOnUiThread(() -> {
                et_qq_email.setText(mailAccount);
                et_qq_authcode.setText(mailAuthCode);
                cb_mail_log.setChecked(logMailEnable);
                cb_vpn_log.setChecked(logVpnEnable);
            });
        } catch (Exception e) {
            saveDefaultConfig();
        }
    }
    private void saveCurrentConfig() {
        try {
            mailAccount = et_qq_email.getText().toString().trim();
            mailAuthCode = et_qq_authcode.getText().toString().trim();

            File file = new File(getFilesDir(), CONFIG_FILE);
            FileWriter fw = new FileWriter(file);
            fw.write(mailAccount + "\r\n");
            fw.write(mailAuthCode + "\r\n");
            fw.write(logMailEnable ? "1\r\n" : "0\r\n");
            fw.write(logVpnEnable ? "1" : "0");
            fw.flush();
            fw.close();
        } catch (Exception ignored) {}
    }
    // 邮箱专用日志
    public void logMail(final String msg) {
        if (!logMailEnable) return;
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            tv_log.append("[邮箱] " + msg + "\n");
        });
    }

    // VPN专用日志
    public static  void logVpn(final String msg) {
        if (!logVpnEnable) return;
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            tv_log.append("[VPN] " + msg + "\n");
        });
    }
    private void saveDefaultConfig() {
        try {
            File file = new File(getFilesDir(), CONFIG_FILE);
            FileWriter fw = new FileWriter(file);
            // 格式：账号、授权码、邮箱日志开关、VPN日志开关
            fw.write("you@qq.com\r\n");
            fw.write("\r\n");
            fw.write("1\r\n");
            fw.write("1\r\n");
            fw.flush();
            fw.close();

            mailAccount = "youacount@qq.com";
            mailAuthCode = "";
            logMailEnable = true;
            logVpnEnable = true;

            runOnUiThread(() -> {
                et_qq_email.setText(mailAccount);
                et_qq_authcode.setText(mailAuthCode);
                cb_mail_log.setChecked(true);
                cb_vpn_log.setChecked(true);
            });
        } catch (Exception ignored) {}
    }
    // 辅助方法：正则提取 IPv6
    private static String extractIPv6WithRegex(String text) {
        String ipv6Pattern =
                "([0-9a-fA-F]{1,4}:){7}[0-9a-fA-F]{1,4}|" +
                        "(([0-9a-fA-F]{1,4}:){0,6}[0-9a-fA-F]{1,4})?::([0-9a-fA-F]{1,4}:){0,6}[0-9a-fA-F]{1,4}";
        Pattern pattern = Pattern.compile(ipv6Pattern);
        Matcher matcher = pattern.matcher(text);
        if (matcher.find()) {
            return matcher.group();
        }
        return null;
    }

    // 简单校验 IPv6 格式（不严谨但够用）
    private static boolean isValidIPv6(String s) {
        return s != null && s.contains(":") && s.length() >= 3;
    }
    /**
     * 通用 IPv6 地址提取正则
     */
    private String extractIPv6(String text) {
        // 匹配完整的 IPv6 地址（支持压缩格式）
        String ipv6Pattern =
                "([0-9a-fA-F]{1,4}:){7}[0-9a-fA-F]{1,4}|" +
                        "(([0-9a-fA-F]{1,4}:){0,6}[0-9a-fA-F]{1,4})?::([0-9a-fA-F]{1,4}:){0,6}[0-9a-fA-F]{1,4}";
        Pattern pattern = Pattern.compile(ipv6Pattern);
        Matcher matcher = pattern.matcher(text);
        if (matcher.find()) {
            return matcher.group();
        }
        return null;
    }
    private void startVpn() {
        logMail("启动VPN");
        startService(new Intent(this, MyVpnService.class));
    }


    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 100 && res == RESULT_OK) startVpn();
    }
}
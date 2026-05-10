package com.example.npc.mail_vpn;

import android.net.VpnService;
import android.os.ParcelFileDescriptor;
import android.content.Intent;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.Socket;

public class MyVpnService extends VpnService {

    public static MyVpnService instance;
    private ParcelFileDescriptor mInterface;
    private volatile boolean isRunning;
    private DatagramSocket socket;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                runVpn();
            }
        }).start();
        return START_STICKY;
    }

    private void runVpn() {
        try {
            String ipv6 = MainActivity.et_ipv6.getText().toString();
            int port = Integer.parseInt(MainActivity.et_port.getText().toString());
            MainActivity.logVpn("连接服务器：" + ipv6 + ":" + port);

            Builder builder = new Builder();
            builder.setSession("IPv6-UDP")
                    .addAddress("10.8.0.2", 24)
                    .addRoute("10.8.0.0", 24)
                    .addRoute("192.168.2.0", 24)
                    .setMtu(1400);

            mInterface = builder.establish();
            MainActivity.logVpn("VPN 虚拟网卡已创建");

            final InputStream vpnIn = new ParcelFileDescriptor.AutoCloseInputStream(mInterface);
            final OutputStream vpnOut = new ParcelFileDescriptor.AutoCloseOutputStream(mInterface);

            socket = new DatagramSocket();
            protect(socket);
            final InetAddress serverAddr = InetAddress.getByName(ipv6);
            final int serverPort = port;
            isRunning = true;
            MainActivity.logVpn("UDP 已创建，等待手机流量...");

            new Thread(new Runnable() {
                @Override
                public void run() {
                    byte[] buffer = new byte[2000];
                    while (isRunning) {
                        try {
                            int len = vpnIn.read(buffer);
                            if(len>0)
                            MainActivity.logVpn("读到流量长度 = " + len);

                            if (len > 0) {
                                DatagramPacket pkt = new DatagramPacket(buffer, len, serverAddr, serverPort);
                                socket.send(pkt);
                                MainActivity.logVpn("已发送到服务端");
                            }
                        } catch (Exception e) {
                            MainActivity.logVpn("读取失败");
                            break;
                        }
                    }
                }
            }).start();

            byte[] recvBuf = new byte[2000];
            while (isRunning) {
                try {
                    DatagramPacket pkt = new DatagramPacket(recvBuf, recvBuf.length);
                    socket.receive(pkt);
                    vpnOut.write(pkt.getData(), 0, pkt.getLength());
                    vpnOut.flush();
                    MainActivity.logVpn("收到回包");
                } catch (Exception e) {
                    MainActivity.logVpn("接收回包失败");
                }
            }

        } catch (Exception e) {
            MainActivity.logVpn("VPN 异常：" + e.getMessage());
        }
    }

    public static void testConnection() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    MainActivity.logVpn("测试连接 10.8.0.1:8089");
                    Socket s = new Socket("10.8.0.1", 8089);
                    instance.protect(s);
                    s.getOutputStream().write("test".getBytes());
                    s.getOutputStream().flush();
                    MainActivity.logVpn("测试包已发送");
                    s.close();
                } catch (Exception e) {
                    MainActivity.logVpn("测试失败：" + e.getMessage());
                }
            }
        }).start();
    }

    @Override
    public void onDestroy() {
        isRunning = false;
        instance = null;
        try {
            if (mInterface != null) mInterface.close();
            if (socket != null) socket.close();
        } catch (Exception ignored) {}
    }
}
#!/usr/bin/env python3
import os
import struct
import socket
import select
import fcntl

TUN_DEV = "/dev/net/tun"
IFF_TUN = 0x0001
IFF_NO_PI = 0x1000

def create_tun(name="tun0"):
    fd = os.open(TUN_DEV, os.O_RDWR)
    ifr = struct.pack('16sH', name.encode(), IFF_TUN | IFF_NO_PI)
    fcntl.ioctl(fd, 0x400454ca, ifr)
    return fd

def ip_from_packet(pkt):
    """从IPv4包中提取源IP和目标IP"""
    if len(pkt) < 20:
        return None, None
    src = socket.inet_ntoa(pkt[12:16])
    dst = socket.inet_ntoa(pkt[16:20])
    return src, dst

SERVER_PORT = 11111
sock = socket.socket(socket.AF_INET6, socket.SOCK_DGRAM)
sock.bind(('::', SERVER_PORT))
print(f"[Server] Listening on UDP port {SERVER_PORT}")

tun_fd = create_tun("vpn_tun")
os.system("ip addr add 10.8.0.1/24 dev vpn_tun")
os.system("ip link set vpn_tun up")
os.system("sysctl -w net.ipv4.ip_forward=1")
# 注意：将 enp6s18 替换为你的内网接口，或者用 eth0 等
os.system("iptables -t nat -A POSTROUTING -s 10.8.0.0/24 -o vmbr0 -j MASQUERADE")#此处填自己对应的网卡名，我这儿是vmbr0

clients = {}  # addr -> virtual_ip

poll = select.poll()
poll.register(tun_fd, select.POLLIN)
poll.register(sock, select.POLLIN)

while True:
    events = poll.poll()
    for fd, _ in events:
        if fd == tun_fd:
            pkt = os.read(tun_fd, 2000)
            src, dst = ip_from_packet(pkt)
            if not dst:
                continue
            # 查找目标IP对应的客户端
            found = None
            for dst_addr, client_addr in clients.items():
                if dst_addr == dst:
                    found = client_addr
                    break
            if found:
                sock.sendto(pkt, found)
        else:  # UDP
            pkt, addr = sock.recvfrom(2000)
            src, dst = ip_from_packet(pkt)
            if not src:
                continue
            print(f"[UDP] recv from {addr} inner {src} -> {dst}")
            if (addr not in clients)or(clients[src] != addr):
                # 使用内层源IP作为该客户端的虚拟IP
                clients[src] = addr
                print(f"[Server] New client {addr} assigned {src}")
                # 添加路由，确保回程包走TUN
                os.system(f"ip route add {src} dev vpn_tun")
            # 将IP包写入TUN设备
            os.write(tun_fd, pkt)
            print(dst)
            print(src)
            print(addr)

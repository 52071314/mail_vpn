import os
import time
import re
import smtplib
smtp_server = 'smtp.qq.com'
smtp_port = 465
from email.mime.text import MIMEText
from email.header import Header
subject = 'pve ip地址'.encode('utf-8')
def getIPv6Addr():
    output = os.popen('ifconfig vmbr0').read()#此处填自己对应的网卡名，我这儿是vmbr0
    line = output.split('\n')
    addr_line = ''
    for i in line:
        if i.find('inet6 240e') != -1:#这个看宽带是哪家的，up是电信所以是240e开头
            addr_line = i
            break
        pass
    addr_line = addr_line.split('inet6 ')[1]
    addr_line = addr_line.split('  pre')[0]
    return addr_line
def send_mail(body):
    msg =MIMEText(body,'plain','utf-8')
    msg['Subject'] = Header(subject,'utf-8')
    #可以自己给自己发送
    msg['From'] = 'youaccout@qq.com'#发送邮箱
    msg['To'] = 'youaccout@qq.com'#接收邮箱
    try:
        server = smtplib.SMTP_SSL(smtp_server,smtp_port)
        server.login('youaccout@qq.com','you code')#第二个参数是你的IMAP QQ邮箱授权码不是密码，需要自己申请
        print('logon ok')
        server.sendmail('youaccout@qq.com','youaccout@qq.com',msg.as_string())#第一个参数是发送邮箱，第二个是接收邮箱，我这一般自己发自己收；第三个参数是内容
        print('mail send finish')
        server.close()
    except smtplib.SMTPException as e:
        print('mail send fail:',str(e.strerror))
ip_str = ''
while True:
    new_addr = getIPv6Addr()
    if ip_str != new_addr:
        ip_str = new_addr
        send_mail(ip_str)
        pass
    time.sleep(1)

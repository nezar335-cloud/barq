package com.nezar.barq;

import java.io.IOException;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class Net {
    static List<String> addresses() {
        List<String> out = new ArrayList<>();
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback()) continue;
                for (InetAddress a : Collections.list(n.getInetAddresses())) {
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) out.add(a.getHostAddress());
                }
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    static void answer(DatagramSocket udp, String name) {
        new Thread(() -> {
            byte[] buf = new byte[64];
            byte[] reply = ("CAM:" + name).getBytes(StandardCharsets.UTF_8);
            while (!udp.isClosed()) {
                try {
                    DatagramPacket p = new DatagramPacket(buf, buf.length);
                    udp.receive(p);
                    udp.send(new DatagramPacket(reply, reply.length, p.getAddress(), p.getPort()));
                } catch (IOException ignored) {
                }
            }
        }).start();
    }

    static String find(int port) {
        try (DatagramSocket udp = new DatagramSocket()) {
            udp.setBroadcast(true);
            udp.setSoTimeout(1500);
            byte[] ask = "CAM?".getBytes(StandardCharsets.UTF_8);
            List<InetAddress> targets = new ArrayList<>();
            targets.add(InetAddress.getByName("255.255.255.255"));
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                for (InterfaceAddress a : n.getInterfaceAddresses()) {
                    if (a.getBroadcast() != null) targets.add(a.getBroadcast());
                }
            }
            for (InetAddress t : targets) {
                try { udp.send(new DatagramPacket(ask, ask.length, t, port)); } catch (IOException ignored) { }
            }
            DatagramPacket p = new DatagramPacket(new byte[128], 128);
            udp.receive(p);
            return p.getAddress().getHostAddress();
        } catch (Exception e) {
            return "";
        }
    }
}

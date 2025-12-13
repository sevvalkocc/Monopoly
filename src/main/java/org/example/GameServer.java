package org.example;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;

public class GameServer {
    public static void main(String[] args) throws IOException {
        // 5555 portundan yayın yapmaya başla
        ServerSocket serverSocket = new ServerSocket(5555);
        System.out.println("--- MONOPOLY DEAL SUNUCUSU ---");
        System.out.println("Oda açıldı, oyuncular bekleniyor...");

        // ---------------------------------------------------------
        // 1. OYUNCUYU BEKLE
        Socket player1 = serverSocket.accept();
        System.out.println("1. Oyuncu Bağlandı! (Diğerini bekliyor...)");

        DataInputStream p1In = new DataInputStream(player1.getInputStream());
        DataOutputStream p1Out = new DataOutputStream(player1.getOutputStream());

        // ---------------------------------------------------------
        // 2. OYUNCUYU BEKLE
        Socket player2 = serverSocket.accept();
        System.out.println("2. Oyuncu Bağlandı! OYUN BAŞLIYOR! 🚀");

        DataInputStream p2In = new DataInputStream(player2.getInputStream());
        DataOutputStream p2Out = new DataOutputStream(player2.getOutputStream());

        // ---------------------------------------------------------
        // SIRA BELİRLEME (İlk komutları gönder)
        // 1. Oyuncuya "Başla" diyoruz
        p1Out.writeUTF("KOMUT_BASLA");

        // 2. Oyuncuya "Bekle" diyoruz
        p2Out.writeUTF("KOMUT_BEKLE");

        // ---------------------------------------------------------
        // KÖPRÜLERİ KUR (Mesajları birbirine ilet)

        // Görev 1: 1. Oyuncudan geleni al -> 2. Oyuncuya aktar
        Thread bridge1to2 = new Thread(() -> {
            while (true) {
                try {
                    String mesaj = p1In.readUTF(); // P1'den oku
                    System.out.println("P1 -> P2: " + mesaj);
                    p2Out.writeUTF(mesaj);         // P2'ye yaz
                } catch (IOException e) {
                    System.out.println("P1 oyundan düştü."); break;
                }
            }
        });

        // Görev 2: 2. Oyuncudan geleni al -> 1. Oyuncuya aktar
        Thread bridge2to1 = new Thread(() -> {
            while (true) {
                try {
                    String mesaj = p2In.readUTF(); // P2'den oku
                    System.out.println("P2 -> P1: " + mesaj);
                    p1Out.writeUTF(mesaj);         // P1'e yaz
                } catch (IOException e) {
                    System.out.println("P2 oyundan düştü."); break;
                }
            }
        });

        // Köprüleri çalıştır (Arka planda sürekli dinlesinler)
        bridge1to2.start();
        bridge2to1.start();
    }
}
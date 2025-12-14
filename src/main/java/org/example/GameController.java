package org.example;

import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.stage.Stage;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.net.URL;
import java.util.*;

public class GameController implements Initializable {

    @FXML private HBox playerHandBox;
    @FXML private HBox opponentHandBox;
    @FXML private GridPane tableGrid;
    @FXML private Button finishTurnBtn;

    // Harita ve Banka
    private Map<String, StackPane> myPropertySets = new HashMap<>();
    private Map<String, StackPane> oppPropertySets = new HashMap<>();
    private StackPane myBankStack = new StackPane();
    private StackPane oppBankStack = new StackPane();

    // Bağlantı
    private Socket socket;
    private DataOutputStream out;
    private DataInputStream in;
    private boolean isMyTurn = false;
    private boolean isGameOver = false;

    // Sayaçlar
    private int movesPlayed = 0;
    private final int MAX_MOVES = 3;
    private final int MAX_HAND_SIZE = 7;
    private int myPropertyCol = 0;
    private int oppPropertyCol = 0;

    private List<String> deck = new ArrayList<>();

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        setupTable();
        prepareDeck();
        dealInitialHand();

        // Rakip eli (Kapalı)
        for (int i = 0; i < 5; i++) createCard("Kapalı", "arka.png", false);

        finishTurnBtn.setDisable(true);
        connectToServer();
    }

    // --- 1. EKSİK OLAN METOD: setMyTurn ---
    private void setMyTurn(boolean t) {
        isMyTurn = t;
        if(t) {
            movesPlayed = 0;
            finishTurnBtn.setDisable(false);
            updateTurnBtn();
            playerHandBox.setOpacity(1);
        } else {
            finishTurnBtn.setDisable(true);
            finishTurnBtn.setText("Bekleniyor...");
            playerHandBox.setOpacity(0.5);
        }
    }

    private void updateTurnBtn() {
        finishTurnBtn.setText("TURU BİTİR (" + (MAX_MOVES-movesPlayed) + ")");
    }

    // --- 2. EKSİK OLAN METOD: handleIncomingMove ---
    private void handleIncomingMove(String fileName) {
        String type = detectCardType(fileName);
        Image img = loadImg(fileName);
        ImageView view = new ImageView(img);
        view.setFitWidth(80); view.setFitHeight(120);
        StackPane visual = new StackPane(view);
        visual.setUserData(fileName);

        // Rakip hamlesi olduğu için false gönderiyoruz
        playCard(visual, type, false);

        // Rakibin elindeki kapalı kartlardan birini siliyoruz
        if(!opponentHandBox.getChildren().isEmpty()) {
            opponentHandBox.getChildren().remove(0);
        }
    }

    // --- 3. EKSİK OLAN METOD: showGameOverAlert ---
    private void showGameOverAlert(String t, String m) {
        isGameOver = true;
        finishTurnBtn.setDisable(true);
        Alert a = new Alert(Alert.AlertType.INFORMATION);
        a.setTitle("Oyun Bitti");
        a.setHeaderText(t);
        a.setContentText(m);
        a.show();
    }

    // --- 4. EKSİK OLAN METOD: checkWin (Kazanma Kontrolü) ---
    private void checkWin() {
        int wins = 0;
        for (String c : myPropertySets.keySet()) {
            // Setin doluluk oranına bak
            if (myPropertySets.get(c).getChildren().size() >= getFullSetSize(c)) {
                wins++;
            }
        }
        if (wins >= 3) {
            showGameOverAlert("KAZANDIN! 🏆", "Tebrikler! 3 Seti Tamamladın.");
            try { out.writeUTF("KOMUT_KAZANDIM"); } catch (IOException e) {}
        }
    }

    // --- SERVER BAĞLANTISI (5 Kart Kuralı Burada) ---
    private void connectToServer() {
        new Thread(() -> {
            try {
                socket = new Socket("localhost", 5555);
                out = new DataOutputStream(socket.getOutputStream());
                in = new DataInputStream(socket.getInputStream());

                while (true) {
                    String msg = in.readUTF();
                    Platform.runLater(() -> {
                        if (isGameOver) return;

                        if (msg.equals("KOMUT_BASLA")) {
                            setMyTurn(true);
                        }
                        else if (msg.equals("KOMUT_BEKLE")) {
                            setMyTurn(false);
                        }
                        else if (msg.equals("KOMUT_TUR_DEVRET")) {
                            setMyTurn(true);

                            // 5 KART KURALI
                            int eldekiKart = playerHandBox.getChildren().size();
                            System.out.println("Tur Başladı. Eldeki Kart: " + eldekiKart);

                            if (eldekiKart == 0) {
                                System.out.println("El boş! 5 Kart çekiliyor...");
                                for(int i=0; i<5; i++) drawCard();
                            } else {
                                System.out.println("El dolu. 2 Kart çekiliyor...");
                                drawCard();
                                drawCard();
                            }

                        } else if (msg.equals("KOMUT_KAZANDIM")) {
                            showGameOverAlert("KAYBETTİNİZ", "Rakip kazandı.");
                        } else {
                            // Yankı Kontrolü: Sıra bendeyse gelen kart mesajını yoksay
                            if (isMyTurn) return;
                            handleIncomingMove(msg);
                        }
                    });
                }
            } catch (IOException e) { System.out.println("Bağlantı hatası"); }
        }).start();
    }

    // --- KART OYNAMA MANTIĞI ---
    private void playCard(StackPane cardVisual, String cardName, boolean isMyTurn) {
        if (isMyTurn) playerHandBox.getChildren().remove(cardVisual);

        if (cardName.equals("Para") || cardName.equals("Aksiyon")) {
            cardVisual.setMouseTransparent(true);
            double shift = (isMyTurn ? myBankStack : oppBankStack).getChildren().size() * 20;
            cardVisual.setTranslateX(shift);
            if (isMyTurn) myBankStack.getChildren().add(cardVisual);
            else oppBankStack.getChildren().add(cardVisual);
        } else {
            String fileName = (String) cardVisual.getUserData();
            String color = getCardColor(fileName);
            Map<String, StackPane> targetMap = isMyTurn ? myPropertySets : oppPropertySets;
            StackPane setStack = targetMap.get(color);

            if (setStack == null) {
                setStack = new StackPane();
                setStack.setAlignment(Pos.TOP_CENTER);
                targetMap.put(color, setStack);
                int r = isMyTurn ? 2 : 1;
                int c = isMyTurn ? ++myPropertyCol : ++oppPropertyCol;
                tableGrid.add(setStack, c, r);
            }

            double offset = setStack.getChildren().size() * 25;
            cardVisual.setTranslateY(offset);
            cardVisual.setTranslateX(0);
            setStack.getChildren().add(cardVisual);
        }
    }

    private void createCard(String name, String fileName, boolean isMine) {
        Image img = loadImg(fileName);
        ImageView view = new ImageView(img);
        view.setFitWidth(80); view.setFitHeight(120);
        StackPane visual = new StackPane(view);
        visual.setUserData(fileName);

        if (isMine) {
            visual.setOnMouseClicked(e -> {
                if (!isMyTurn || isGameOver) return;
                if (movesPlayed >= MAX_MOVES) {
                    showAlert("HAMLE BİTTİ", "Max 3 hamle!");
                    return;
                }
                try {
                    if (out != null) out.writeUTF(fileName);
                    String type = detectCardType(fileName);
                    playCard(visual, type, true);
                    movesPlayed++;
                    updateTurnBtn();
                    checkWin();
                } catch (IOException ex) { ex.printStackTrace(); }
            });
            playerHandBox.getChildren().add(visual);
        } else {
            opponentHandBox.getChildren().add(visual);
        }
    }

    // --- YARDIMCI METODLAR ---
    private void drawCard() {
        if (deck.isEmpty()) {
            System.out.println("Deste bitti!");
            return;
        }
        String f = deck.remove(0);
        createCard(detectCardType(f), f, true);
    }

    private Image loadImg(String name) {
        try {
            if (getClass().getResourceAsStream("/" + name) == null) {
                System.out.println("RESİM YOK: " + name);
                return new Image(getClass().getResourceAsStream("/arka.png"));
            }
            return new Image(getClass().getResourceAsStream("/" + name));
        } catch (Exception e) {
            return new Image(getClass().getResourceAsStream("/arka.png"));
        }
    }

    private String detectCardType(String fileName) {
        if (fileName.contains("para")) return "Para";
        if (fileName.contains("action")) return "Aksiyon";
        return "Tapu";
    }

    private int getFullSetSize(String color) {
        switch (color) {
            case "DARK_BLUE": return 2;
            case "BROWN": return 2;
            case "UTILITY": return 2;
            case "STATION": return 4;
            default: return 3;
        }
    }

    private String getCardColor(String fileName) {
        fileName = fileName.toLowerCase();
        if (fileName.contains("blue") && !fileName.contains("light")) return "DARK_BLUE";
        if (fileName.contains("brown")) return "BROWN";
        if (fileName.contains("green")) return "GREEN";
        if (fileName.contains("yellow")) return "YELLOW";
        if (fileName.contains("red")) return "RED";
        if (fileName.contains("orange")) return "ORANGE";
        if (fileName.contains("pink")) return "PINK";
        if (fileName.contains("light") || fileName.contains("oriental") || fileName.contains("connecticut")) return "LIGHT_BLUE";
        if (fileName.contains("railroad") || fileName.contains("station")) return "STATION";
        if (fileName.contains("utility") || fileName.contains("electric") || fileName.contains("water")) return "UTILITY";
        if (fileName.contains("boardwalk") || fileName.contains("mayfair")) return "DARK_BLUE";
        if (fileName.contains("baltic") || fileName.contains("oldkent")) return "BROWN";
        return "OTHER";
    }

    private void showAlert(String t, String m) {
        Alert a = new Alert(Alert.AlertType.INFORMATION);
        a.setTitle(t); a.setHeaderText(t); a.setContentText(m); a.show();
    }

    @FXML public void onFinishTurnClick() {
        if (!isMyTurn || isGameOver) return;
        if (playerHandBox.getChildren().size() > MAX_HAND_SIZE) {
            showAlert("KART LİMİTİ", "Elinde 7'den fazla kart var.");
            return;
        }
        try { out.writeUTF("KOMUT_TUR_DEVRET"); setMyTurn(false); } catch (IOException e) {}
    }

    private void setupTable() {
        tableGrid.setVgap(20); tableGrid.setHgap(15); tableGrid.setPadding(new Insets(20));

        Label lblOpp = new Label("RAKİBİN BANKASI"); lblOpp.setTextFill(Color.DARKRED);
        lblOpp.setFont(Font.font("Arial", FontWeight.BOLD, 14));
        VBox oppBox = new VBox(5, lblOpp, oppBankStack); oppBox.setAlignment(Pos.CENTER);
        tableGrid.add(oppBox, 0, 0);

        Label lblMe = new Label("BENİM BANKAM"); lblMe.setTextFill(Color.DARKGREEN);
        lblMe.setFont(Font.font("Arial", FontWeight.BOLD, 14));
        VBox myBox = new VBox(5, myBankStack, lblMe); myBox.setAlignment(Pos.CENTER);
        tableGrid.add(myBox, 0, 3);

        myBankStack.setOnMouseClicked(e -> showBank(myBankStack, "Benim Bankam"));
        oppBankStack.setOnMouseClicked(e -> showBank(oppBankStack, "Rakip Bankası"));

        playerHandBox.setSpacing(-30); opponentHandBox.setSpacing(5);
    }

    private void dealInitialHand() { for(int i=0; i<5; i++) drawCard(); }

    private void prepareDeck() {
        deck.clear();
        // Para
        addCardsToDeck("para_10m.png", 1);
        addCardsToDeck("para_5m.png", 2);
        addCardsToDeck("para_4m.png", 3);
        addCardsToDeck("para_3m.png", 3);
        addCardsToDeck("para_2m.png", 5);
        addCardsToDeck("para_1m.png", 6);
        // Mülk
        addCardsToDeck("blue_boardwalk.png", 1);
        addCardsToDeck("blue_parkplace.png", 1);
        addCardsToDeck("brown_baltic.png", 1);
        addCardsToDeck("brown_mediterranean.png", 1);
        addCardsToDeck("green_pacific.png", 1);
        addCardsToDeck("green_carolina.png", 1);
        addCardsToDeck("green_pennsylvania.png", 1);
        addCardsToDeck("yellow_atlantic.png", 1);
        addCardsToDeck("yellow_ventnor.png", 1);
        addCardsToDeck("yellow_marvin.png", 1);
        addCardsToDeck("red_indiana.png", 1);
        addCardsToDeck("red_illinois.png", 1);
        addCardsToDeck("red_kentucky.png", 1);
        addCardsToDeck("orange_newyork.png", 1);
        addCardsToDeck("orange_tennessee.png", 1);
        addCardsToDeck("orange_stjames.png", 1);
        addCardsToDeck("pink_stcharles.png", 1);
        addCardsToDeck("pink_virginia.png", 1);
        addCardsToDeck("pink_states.png", 1);
        addCardsToDeck("lightblue_oriental.png", 1);
        addCardsToDeck("lightblue_vermont.png", 1);
        addCardsToDeck("lightblue_connecticut.png", 1);
        addCardsToDeck("railroad_bo.png", 1);
        addCardsToDeck("railroad_short.png", 1);
        addCardsToDeck("railroad_reading.png", 1);
        addCardsToDeck("railroad_penn.png", 1);
        addCardsToDeck("utility_electric.png", 1);
        addCardsToDeck("utility_water.png", 1);
        // Aksiyon
        addCardsToDeck("action_dealbreaker.png", 2);
        addCardsToDeck("action_justsayno.png", 3);
        addCardsToDeck("action_slydeal.png", 3);
        addCardsToDeck("action_forcedeal.png", 3);
        addCardsToDeck("action_debtcollector.png", 3);
        addCardsToDeck("action_itsmybirthday.png", 3);
        addCardsToDeck("action_passgo.png", 10);
        addCardsToDeck("action_house.png", 3);
        addCardsToDeck("action_hotel.png", 2);
        addCardsToDeck("action_doublerent.png", 2);

        Collections.shuffle(deck);
    }

    private void addCardsToDeck(String fileName, int count) {
        for (int i = 0; i < count; i++) deck.add(fileName);
    }

    private void showBank(StackPane s, String t) {
        if(s.getChildren().isEmpty()) return;
        Stage p = new Stage(); p.setTitle(t);
        FlowPane f = new FlowPane(); f.setPadding(new Insets(10)); f.setHgap(10);
        for(Node n : s.getChildren()) {
            String name = (String) n.getUserData();
            ImageView v = new ImageView(loadImg(name));
            v.setFitWidth(80); v.setFitHeight(120);
            f.getChildren().add(v);
        }
        p.setScene(new Scene(new ScrollPane(f), 400, 300)); p.show();
    }
}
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

    @FXML
    private HBox playerHandBox;
    @FXML
    private HBox opponentHandBox;
    @FXML
    private GridPane tableGrid;
    @FXML
    private Button finishTurnBtn;

    // Harita ve Banka
    private Map<String, StackPane> myPropertySets = new HashMap<>();
    private Map<String, StackPane> oppPropertySets = new HashMap<>();
    private StackPane myBankStack = new StackPane();
    private StackPane oppBankStack = new StackPane();

    // Ba�lant�
    private Socket socket;
    private DataOutputStream out;
    private DataInputStream in;
    private boolean isMyTurn = false;
    private boolean isGameOver = false;

    // Saya�lar
    private int movesPlayed = 0;
    private final int MAX_MOVES = 3;
    private final int MAX_HAND_SIZE = 7;
    private int myPropertyCol = 0;
    private int oppPropertyCol = 0;

    private List<String> deck = new ArrayList<>();

    // Payment Selection State
    private boolean isPaymentMode = false;
    private int paymentAmountNeeded = 0;
    private int paymentAmountSelected = 0;
    private List<StackPane> selectedPaymentCards = new ArrayList<>();

    // Double Rent State
    private boolean isDoublePaymentActive = false;

    // Pending Action State (for Just Say No blocking)
    private String pendingActionType = null;
    private String pendingActionData = null;

    // First turn flag - players don't draw 2 cards on their first turn
    private boolean isFirstTurn = true;
    private boolean opponentFirstTurn = true;

    // Player names for winner tracking
    private String myName = "Ben";
    private String opponentName = "Rakip"; // Track if opponent hasn't had their first turn yet

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        // Get player name from login
        myName = LoginController.myPlayerName;

        setupTable();
        prepareDeck();
        dealInitialHand();

        // Rakip eli (Kapali)
        for (int i = 0; i < 5; i++)
            createCard("Kapali", "arka.png", false);

        finishTurnBtn.setDisable(true);
        connectToServer();
    }

    // --- 1. EKS�K OLAN METOD: setMyTurn ---
    private void setMyTurn(boolean t) {
        isMyTurn = t;
        if (t) {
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
        finishTurnBtn.setText("TURU B�T�R (" + (MAX_MOVES - movesPlayed) + ")");
    }

    // --- 2. EKS�K OLAN METOD: handleIncomingMove ---
    private void handleIncomingMove(String fileName) {
        String type = detectCardType(fileName);
        Image img = loadImg(fileName);
        ImageView view = new ImageView(img);
        view.setFitWidth(80);
        view.setFitHeight(120);
        StackPane visual = new StackPane(view);
        visual.setUserData(fileName);

        // Rakip hamlesi oldu�u i�in false g�nderiyoruz
        playCard(visual, type, false);

        // Rakibin elindeki kapal� kartlardan birini siliyoruz
        if (!opponentHandBox.getChildren().isEmpty()) {
            opponentHandBox.getChildren().remove(0);
        }
    }

    // --- 3. EKS�K OLAN METOD: showGameOverAlert ---
    private void showGameOverAlert(String t, String m) {
        isGameOver = true;
        finishTurnBtn.setDisable(true);
        Alert a = new Alert(Alert.AlertType.INFORMATION);
        a.setTitle("Oyun Bitti");
        a.setHeaderText(t);
        a.setContentText(m);
        a.show();
    }

    // --- 4. checkWin (Kazanma Kontrolu) ---
    private void checkWin() {
        int wins = 0;
        for (String c : myPropertySets.keySet()) {
            if (myPropertySets.get(c).getChildren().size() >= getFullSetSize(c)) {
                wins++;
            }
        }
        if (wins >= 3) {
            showGameOverAlert("KAZANDIN!", "Tebrikler " + myName + "! 3 Seti Tamamladin.");
            saveWinnerToJson(myName, opponentName);
            try {
                out.writeUTF("KOMUT_KAZANDIM");
            } catch (IOException e) {
            }
        }
    }

    // Save winner to JSON file
    private void saveWinnerToJson(String winner, String loser) {
        try {
            java.io.File file = new java.io.File("winners.json");
            StringBuilder existingContent = new StringBuilder();

            if (file.exists()) {
                java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.FileReader(file));
                String line;
                while ((line = reader.readLine()) != null) {
                    existingContent.append(line);
                }
                reader.close();
            }

            java.time.LocalDateTime now = java.time.LocalDateTime.now();
            String dateStr = now.format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
            String newEntry = "{\"winner\":\"" + winner + "\",\"loser\":\"" + loser + "\",\"date\":\"" + dateStr
                    + "\"}";

            String jsonContent;
            if (existingContent.length() > 2) {
                String existing = existingContent.toString().trim();
                existing = existing.substring(0, existing.length() - 1);
                jsonContent = existing + "," + newEntry + "]";
            } else {
                jsonContent = "[" + newEntry + "]";
            }

            java.io.FileWriter writer = new java.io.FileWriter(file);
            writer.write(jsonContent);
            writer.close();
            System.out.println("Kazanan kaydedildi: " + winner);
        } catch (Exception e) {
            System.out.println("Kazanan kaydedilemedi: " + e.getMessage());
        }
    }

    // --- SERVER BAĞLANTISI (5 Kart Kurali Burada) ---
    private void connectToServer() {
        new Thread(() -> {
            try {
                socket = new Socket("localhost", 5555);
                out = new DataOutputStream(socket.getOutputStream());
                in = new DataInputStream(socket.getInputStream());

                // Send my name to server
                out.writeUTF("NAME:" + myName);

                while (true) {
                    String msg = in.readUTF();
                    Platform.runLater(() -> {
                        if (isGameOver)
                            return;

                        // Handle opponent name
                        if (msg.startsWith("NAME:")) {
                            opponentName = msg.substring(5);
                            System.out.println("Rakip ismi: " + opponentName);
                            return;
                        }

                        if (msg.equals("KOMUT_BASLA")) {
                            setMyTurn(true);
                            // First player starts - mark first turn as used
                            System.out.println("Ilk oyuncu - tur basliyor, kart cekilmiyor.");
                            isFirstTurn = false;
                        } else if (msg.equals("KOMUT_BEKLE")) {
                            setMyTurn(false);
                        } else if (msg.equals("KOMUT_TUR_DEVRET")) {
                            setMyTurn(true);

                            // 5 KART Kurali - Skip drawing on first turn
                            int eldekiKart = playerHandBox.getChildren().size();
                            System.out.println("Tur Basladi. Eldeki Kart: " + eldekiKart + ", Ilk Tur: " + isFirstTurn);

                            if (isFirstTurn) {
                                // First turn - don't draw cards, just start playing
                                System.out.println("Ilk tur - kart cekilmiyor.");
                                isFirstTurn = false;
                            } else if (eldekiKart == 0) {
                                System.out.println("El bo�! 5 Kart �ekiliyor...");
                                for (int i = 0; i < 5; i++)
                                    drawCard();
                            } else {
                                System.out.println("El dolu. 2 Kart �ekiliyor...");
                                drawCard();
                                drawCard();
                            }

                        } else if (msg.equals("KOMUT_KAZANDIM")) {
                            showGameOverAlert("KAYBETT�N�Z", "Rakip kazand�.");
                        } else if (msg.startsWith("ACTION_REQUEST:")) {
                            // Opponent is requesting an action - we can block or accept
                            handleIncomingActionRequest(msg);
                        } else if (msg.startsWith("ACTION_ACCEPT:")) {
                            // Opponent accepted our action - now execute it
                            handleActionAccepted(msg);
                        } else if (msg.startsWith("ACTION:")) {
                            handleIncomingAction(msg);
                        } else {
                            // Yank� Kontrol�: S�ra bendeyse gelen kart mesaj�n� yoksay
                            if (isMyTurn)
                                return;
                            handleIncomingMove(msg);
                        }
                    });
                }
            } catch (IOException e) {
                System.out.println("Ba�lant� hatas�");
            }
        }).start();
    }

    // --- KART OYNAMA MANTIĞI ---
    private void playCard(StackPane cardVisual, String cardName, boolean isMyTurn) {
        if (isMyTurn)
            playerHandBox.getChildren().remove(cardVisual);

        if (cardName.equals("Para") || cardName.equals("Aksiyon")) {
            cardVisual.setMouseTransparent(true);
            double shift = (isMyTurn ? myBankStack : oppBankStack).getChildren().size() * 20;
            cardVisual.setTranslateX(shift);
            if (isMyTurn)
                myBankStack.getChildren().add(cardVisual);
            else
                oppBankStack.getChildren().add(cardVisual);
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
        view.setFitWidth(80);
        view.setFitHeight(120);
        StackPane visual = new StackPane(view);
        visual.setUserData(fileName);

        if (isMine) {
            visual.setOnMouseClicked(e -> {
                // PAYMENT MODE - If in payment mode, use payment selection
                if (isPaymentMode) {
                    selectCardForPayment(visual);
                    return;
                }

                // NORMAL MODE - Regular card playing logic
                if (!isMyTurn || isGameOver)
                    return;
                if (movesPlayed >= MAX_MOVES) {
                    showAlert("HAMLE Bitti", "Max 3 hamle!");
                    return;
                }
                try {
                    String type = detectCardType(fileName);
                    if (type.equals("Aksiyon")) {
                        playerHandBox.getChildren().remove(visual);
                        handleActionCard(fileName);
                        movesPlayed++;
                        updateTurnBtn();
                    } else {
                        if (out != null)
                            out.writeUTF(fileName);
                        playCard(visual, type, true);
                        movesPlayed++;
                        updateTurnBtn();
                        checkWin();
                    }
                } catch (Exception ex) {
                }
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
                System.out.println("RES�M YOK: " + name);
                return new Image(getClass().getResourceAsStream("/arka.png"));
            }
            return new Image(getClass().getResourceAsStream("/" + name));
        } catch (Exception e) {
            return new Image(getClass().getResourceAsStream("/arka.png"));
        }
    }

    private String detectCardType(String fileName) {
        if (fileName.contains("para"))
            return "Para";
        if (fileName.contains("action"))
            return "Aksiyon";
        return "Tapu";
    }

    private int getFullSetSize(String color) {
        switch (color) {
            case "DARK_BLUE":
                return 2;
            case "BROWN":
                return 2;
            case "UTILITY":
                return 2;
            case "STATION":
                return 4;
            default:
                return 3;
        }
    }

    private String getCardColor(String fileName) {
        fileName = fileName.toLowerCase();
        if (fileName.contains("blue") && !fileName.contains("light"))
            return "DARK_BLUE";
        if (fileName.contains("brown"))
            return "BROWN";
        if (fileName.contains("green"))
            return "GREEN";
        if (fileName.contains("yellow"))
            return "YELLOW";
        if (fileName.contains("red"))
            return "RED";
        if (fileName.contains("orange"))
            return "ORANGE";
        if (fileName.contains("pink"))
            return "PINK";
        if (fileName.contains("light") || fileName.contains("oriental") || fileName.contains("connecticut"))
            return "LIGHT_BLUE";
        if (fileName.contains("railroad") || fileName.contains("station"))
            return "STATION";
        if (fileName.contains("utility") || fileName.contains("electric") || fileName.contains("water"))
            return "UTILITY";
        if (fileName.contains("boardwalk") || fileName.contains("mayfair"))
            return "DARK_BLUE";
        if (fileName.contains("baltic") || fileName.contains("oldkent"))
            return "BROWN";
        return "OTHER";
    }

    // Convert file name to user-friendly display name
    private String getPropertyDisplayName(String fileName) {
        if (fileName == null)
            return "Bilinmeyen";

        String lower = fileName.toLowerCase().replace(".png", "").replace("_", " ");

        // Get color in Turkish
        String colorTr = "";
        if (lower.contains("blue") && !lower.contains("light"))
            colorTr = "Koyu Mavi";
        else if (lower.contains("light") || lower.contains("oriental") || lower.contains("connecticut")
                || lower.contains("vermont"))
            colorTr = "Açık Mavi";
        else if (lower.contains("brown") || lower.contains("baltic") || lower.contains("mediterranean"))
            colorTr = "Kahverengi";
        else if (lower.contains("green"))
            colorTr = "Yeşil";
        else if (lower.contains("yellow"))
            colorTr = "Sar�";
        else if (lower.contains("red"))
            colorTr = "K�rm�z�";
        else if (lower.contains("orange"))
            colorTr = "Turuncu";
        else if (lower.contains("pink"))
            colorTr = "Pembe";
        else if (lower.contains("railroad"))
            colorTr = "Demiryolu";
        else if (lower.contains("utility") || lower.contains("electric") || lower.contains("water"))
            colorTr = "Hizmet";

        // Get property name
        String propName = fileName.replace(".png", "");
        // Remove color prefix
        propName = propName.replaceAll("^(blue|brown|green|yellow|red|orange|pink|lightblue|railroad|utility)_", "");
        // Capitalize first letter
        if (propName.length() > 0) {
            propName = propName.substring(0, 1).toUpperCase() + propName.substring(1);
        }

        if (colorTr.isEmpty()) {
            return propName;
        }
        return colorTr + " - " + propName;
    }

    // Convert color code to Turkish display name
    private String getColorDisplayName(String colorCode) {
        if (colorCode == null)
            return "Bilinmeyen";
        switch (colorCode.toUpperCase()) {
            case "DARK_BLUE":
                return "Koyu Mavi";
            case "LIGHT_BLUE":
                return "Açık Mavi";
            case "BROWN":
                return "Kahverengi";
            case "GREEN":
                return "Ye�il";
            case "YELLOW":
                return "Sar�";
            case "RED":
                return "Kırmızı";
            case "ORANGE":
                return "Turuncu";
            case "PINK":
                return "Pembe";
            case "STATION":
                return "Demiryolu";
            case "UTILITY":
                return "Hizmet";
            default:
                return colorCode;
        }
    }

    private void showAlert(String t, String m) {
        Alert a = new Alert(Alert.AlertType.INFORMATION);
        a.setTitle(t);
        a.setHeaderText(t);
        a.setContentText(m);
        a.show();
    }

    @FXML
    public void onFinishTurnClick() {
        if (!isMyTurn || isGameOver)
            return;
        if (playerHandBox.getChildren().size() > MAX_HAND_SIZE) {
            showAlert("KART LİMİTİ", "Elinde 7'den fazla kart var.");
            return;
        }
        try {
            out.writeUTF("KOMUT_TUR_DEVRET");
            setMyTurn(false);

            // Opponent will draw 2 cards when they receive our turn transfer
            // Add 2 hidden cards to their hand display (unless it's their first turn)
            if (opponentFirstTurn) {
                // First turn transfer to opponent - they don't draw
                opponentFirstTurn = false;
            } else {
                // Normal game flow - opponent draws 2 cards
                createCard("Kapalı", "arka.png", false);
                createCard("Kapalı", "arka.png", false);
            }
        } catch (IOException e) {
        }
    }

    private void setupTable() {
        tableGrid.setVgap(20);
        tableGrid.setHgap(15);
        tableGrid.setPadding(new Insets(20));

        Label lblOpp = new Label("RAKİBİN BANKASI");
        lblOpp.setTextFill(Color.DARKRED);
        lblOpp.setFont(Font.font("Arial", FontWeight.BOLD, 14));
        VBox oppBox = new VBox(5, lblOpp, oppBankStack);
        oppBox.setAlignment(Pos.CENTER);
        tableGrid.add(oppBox, 0, 0);

        Label lblMe = new Label("BENİM BANKAM");
        lblMe.setTextFill(Color.DARKGREEN);
        lblMe.setFont(Font.font("Arial", FontWeight.BOLD, 14));
        VBox myBox = new VBox(5, myBankStack, lblMe);
        myBox.setAlignment(Pos.CENTER);
        tableGrid.add(myBox, 0, 3);

        myBankStack.setOnMouseClicked(e -> showBank(myBankStack, "Benim Bankam"));
        oppBankStack.setOnMouseClicked(e -> showBank(oppBankStack, "Rakip Bankası"));

        playerHandBox.setSpacing(-30);
        opponentHandBox.setSpacing(5);
    }

    private void dealInitialHand() {
        for (int i = 0; i < 5; i++)
            drawCard();
    }

    private void prepareDeck() {
        deck.clear();
        // Para
        addCardsToDeck("para_10m.png", 1);
        addCardsToDeck("para_5m.png", 2);
        addCardsToDeck("para_4m.png", 3);
        addCardsToDeck("para_3m.png", 3);
        addCardsToDeck("para_2m.png", 5);
        addCardsToDeck("para_1m.png", 6);
        // M�lk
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
        for (int i = 0; i < count; i++)
            deck.add(fileName);
    }

    private void showBank(StackPane s, String t) {
        if (s.getChildren().isEmpty())
            return;
        Stage p = new Stage();
        p.setTitle(t);
        FlowPane f = new FlowPane();
        f.setPadding(new Insets(10));
        f.setHgap(10);
        for (Node n : s.getChildren()) {
            String name = (String) n.getUserData();
            ImageView v = new ImageView(loadImg(name));
            v.setFitWidth(80);
            v.setFitHeight(120);
            f.getChildren().add(v);
        }
        p.setScene(new Scene(new ScrollPane(f), 400, 300));
        p.show();
    }

    // ========== AKS�YON KARTI FONKS�YONLARI ==========

    private void handleActionCard(String fileName) {
        String lower = fileName.toLowerCase();

        if (lower.contains("passgo")) {
            drawCard();
            drawCard();
            showAlert("PASS GO", "2 kart çektin!");
            try {
                if (out != null)
                    out.writeUTF("ACTION:passgo");
            } catch (IOException e) {
            }
        } else if (lower.contains("slydeal")) {
            StackPane prop = selectOpponentProperty();
            if (prop != null) {
                String propFile = (String) prop.getUserData();
                // DON'T transfer yet - send request and wait for response
                pendingActionType = "slydeal";
                pendingActionData = propFile;
                showAlert("SLY DEAL", "M�lk �alma isteği gönderildi... Rakip yanıt bekliyor.");
                try {
                    if (out != null)
                        out.writeUTF("ACTION_REQUEST:slydeal:" + propFile);
                } catch (IOException e) {
                }
            }
        } else if (lower.contains("dealbreaker")) {
            List<String> completeSets = new ArrayList<>();
            for (String color : oppPropertySets.keySet()) {
                if (oppPropertySets.get(color).getChildren().size() >= getFullSetSize(color)) {
                    completeSets.add(color);
                }
            }
            if (!completeSets.isEmpty()) {
                // Create Turkish display names
                List<String> displayChoices = new ArrayList<>();
                Map<String, String> displayToColor = new HashMap<>();
                for (String color : completeSets) {
                    String displayName = getColorDisplayName(color);
                    displayChoices.add(displayName);
                    displayToColor.put(displayName, color);
                }

                javafx.scene.control.ChoiceDialog<String> dialog = new javafx.scene.control.ChoiceDialog<>(
                        displayChoices.get(0), displayChoices);
                dialog.setTitle("Deal Breaker");
                dialog.setHeaderText("Hangi seti �almak istiyorsun?");
                Optional<String> result = dialog.showAndWait();
                if (result.isPresent()) {
                    String color = displayToColor.get(result.get());
                    // DON'T transfer yet - send request and wait for response
                    pendingActionType = "dealbreaker";
                    pendingActionData = color;
                    showAlert("DEAL BREAKER", "Set çalma isteği gönderildi... Rakip yanıt bekliyor.");
                    try {
                        if (out != null)
                            out.writeUTF("ACTION_REQUEST:dealbreaker:" + color);
                    } catch (IOException e) {
                    }
                }
            } else {
                showAlert("DEAL BREAKER", "Rakipte tam set yok!");
            }
        } else if (lower.contains("debtcollector")) {
            showAlert("DEBT COLLECTOR", "Rakipten 5M talep edildi! Rakip �demeyi se�iyor...");
            try {
                if (out != null)
                    out.writeUTF("ACTION:debt:5");
            } catch (IOException e) {
            }
        } else if (lower.contains("birthday")) {
            showAlert("IT'S MY BIRTHDAY", "Rakipten 2M talep edildi! Rakip ödemeyi seçiyor...");
            try {
                if (out != null)
                    out.writeUTF("ACTION:birthday:2");
            } catch (IOException e) {
            }
        } else if (lower.contains("house")) {
            // House: User chooses - add to set OR put in bank as 3M
            javafx.scene.control.Alert choiceAlert = new javafx.scene.control.Alert(
                    javafx.scene.control.Alert.AlertType.CONFIRMATION);
            choiceAlert.setTitle("EV KARTI");
            choiceAlert.setHeaderText("Ev kartını nasıl kullanmak istiyorsun?");

            javafx.scene.control.ButtonType btnSet = new javafx.scene.control.ButtonType("Tapu Setine Ekle");
            javafx.scene.control.ButtonType btnBank = new javafx.scene.control.ButtonType("Bankaya Koy (3M)");
            javafx.scene.control.ButtonType btnCancel = new javafx.scene.control.ButtonType("İptal",
                    javafx.scene.control.ButtonBar.ButtonData.CANCEL_CLOSE);

            choiceAlert.getButtonTypes().setAll(btnSet, btnBank, btnCancel);
            Optional<javafx.scene.control.ButtonType> result = choiceAlert.showAndWait();

            if (result.isPresent() && result.get() == btnSet) {
                // Find complete sets WITHOUT house
                List<String> availableSets = new ArrayList<>();
                for (String color : myPropertySets.keySet()) {
                    StackPane setStack = myPropertySets.get(color);
                    if (setStack.getChildren().size() >= getFullSetSize(color) && !hasHouse(setStack)) {
                        availableSets.add(color);
                    }
                }

                if (availableSets.isEmpty()) {
                    showAlert("HOUSE", "Ev eklenebilecek tam set yok!");
                } else {
                    // Create Turkish display names
                    List<String> displayChoices = new ArrayList<>();
                    Map<String, String> displayToColor = new HashMap<>();
                    for (String color : availableSets) {
                        String displayName = getColorDisplayName(color);
                        displayChoices.add(displayName);
                        displayToColor.put(displayName, color);
                    }

                    javafx.scene.control.ChoiceDialog<String> dialog = new javafx.scene.control.ChoiceDialog<>(
                            displayChoices.get(0), displayChoices);
                    dialog.setTitle("Ev Kartı");
                    dialog.setHeaderText("Hangi sete ev eklemek istiyorsun?");
                    Optional<String> setChoice = dialog.showAndWait();

                    if (setChoice.isPresent()) {
                        String color = displayToColor.get(setChoice.get());
                        String displayName = setChoice.get();
                        StackPane setStack = myPropertySets.get(color);

                        Image img = loadImg(fileName);
                        ImageView view = new ImageView(img);
                        view.setFitWidth(40);
                        view.setFitHeight(40);
                        StackPane houseVisual = new StackPane(view);
                        houseVisual.setUserData("HOUSE:" + fileName);

                        double offset = setStack.getChildren().size() * 25;
                        houseVisual.setTranslateY(offset);
                        setStack.getChildren().add(houseVisual);

                        showAlert("HOUSE", "Ev " + displayName + " setine eklendi!");
                        try {
                            if (out != null)
                                out.writeUTF("ACTION:house:" + color);
                        } catch (IOException e) {
                        }
                    }
                }
            } else if (result.isPresent() && result.get() == btnBank) {
                // Add to bank as 3M
                Image img = loadImg(fileName);
                ImageView view = new ImageView(img);
                view.setFitWidth(80);
                view.setFitHeight(120);
                StackPane visual = new StackPane(view);
                visual.setUserData(fileName);
                visual.setMouseTransparent(true);
                double shift2 = myBankStack.getChildren().size() * 20;
                visual.setTranslateX(shift2);
                myBankStack.getChildren().add(visual);
                showAlert("BANKA", "Ev kartı 3M olarak bankaya eklendi!");
            }
        } else if (lower.contains("hotel")) {
            // Hotel: User chooses - add to set (requires house) OR put in bank as 4M
            javafx.scene.control.Alert choiceAlert = new javafx.scene.control.Alert(
                    javafx.scene.control.Alert.AlertType.CONFIRMATION);
            choiceAlert.setTitle("OTEL KARTI");
            choiceAlert.setHeaderText("Otel kartını nasıl kullanmak istiyorsun?");
            choiceAlert.setContentText("Not: Otel sadece EV OLAN setlere eklenebilir!");

            javafx.scene.control.ButtonType btnSet = new javafx.scene.control.ButtonType("Tapu Setine Ekle");
            javafx.scene.control.ButtonType btnBank = new javafx.scene.control.ButtonType("Bankaya Koy (4M)");
            javafx.scene.control.ButtonType btnCancel = new javafx.scene.control.ButtonType("İptal",
                    javafx.scene.control.ButtonBar.ButtonData.CANCEL_CLOSE);

            choiceAlert.getButtonTypes().setAll(btnSet, btnBank, btnCancel);
            Optional<javafx.scene.control.ButtonType> result = choiceAlert.showAndWait();

            if (result.isPresent() && result.get() == btnSet) {
                // Find sets with house but WITHOUT hotel
                List<String> setsWithHouse = new ArrayList<>();
                for (String color : myPropertySets.keySet()) {
                    StackPane setStack = myPropertySets.get(color);
                    if (setStack.getChildren().size() >= getFullSetSize(color) &&
                            hasHouse(setStack) && !hasHotel(setStack)) {
                        setsWithHouse.add(color);
                    }
                }

                if (setsWithHouse.isEmpty()) {
                    showAlert("OTEL", "Otel eklenebilecek set yok!\n(Önce ev eklemen gerekiyor)");
                } else {
                    // Create Turkish display names
                    List<String> displayChoices = new ArrayList<>();
                    Map<String, String> displayToColor = new HashMap<>();
                    for (String color : setsWithHouse) {
                        String displayName = getColorDisplayName(color);
                        displayChoices.add(displayName);
                        displayToColor.put(displayName, color);
                    }

                    javafx.scene.control.ChoiceDialog<String> dialog = new javafx.scene.control.ChoiceDialog<>(
                            displayChoices.get(0), displayChoices);
                    dialog.setTitle("Otel Kartı");
                    dialog.setHeaderText("Hangi sete otel eklemek istiyorsun?");
                    Optional<String> setChoice = dialog.showAndWait();

                    if (setChoice.isPresent()) {
                        String color = displayToColor.get(setChoice.get());
                        String displayName = setChoice.get();
                        StackPane setStack = myPropertySets.get(color);

                        Image img = loadImg(fileName);
                        ImageView view = new ImageView(img);
                        view.setFitWidth(40);
                        view.setFitHeight(40);
                        StackPane hotelVisual = new StackPane(view);
                        hotelVisual.setUserData("HOTEL:" + fileName);

                        double offset = setStack.getChildren().size() * 25;
                        hotelVisual.setTranslateY(offset);
                        setStack.getChildren().add(hotelVisual);

                        showAlert("HOTEL", "Otel " + displayName + " setine eklendi!");
                        try {
                            if (out != null)
                                out.writeUTF("ACTION:hotel:" + color);
                        } catch (IOException e) {
                        }
                    }
                }
            } else if (result.isPresent() && result.get() == btnBank) {
                // Add to bank as 4M
                Image img = loadImg(fileName);
                ImageView view = new ImageView(img);
                view.setFitWidth(80);
                view.setFitHeight(120);
                StackPane visual = new StackPane(view);
                visual.setUserData(fileName);
                visual.setMouseTransparent(true);
                double shift2 = myBankStack.getChildren().size() * 20;
                visual.setTranslateX(shift2);
                myBankStack.getChildren().add(visual);
                showAlert("BANKA", "Otel kartı 4M olarak bankaya eklendi!");
            }
        } else if (lower.contains("forcedeal")) {
            // Force Deal: Swap one of my properties for one of opponent's properties
            // First select my property
            List<StackPane> myProps = new ArrayList<>();
            for (StackPane setStack : myPropertySets.values()) {
                for (Node node : setStack.getChildren()) {
                    if (node instanceof StackPane) {
                        String userData = (String) node.getUserData();
                        if (userData != null && !userData.startsWith("HOUSE:") && !userData.startsWith("HOTEL:")) {
                            myProps.add((StackPane) node);
                        }
                    }
                }
            }

            if (myProps.isEmpty()) {
                showAlert("FORCE DEAL", "Senin mülkün yok!");
                return;
            }

            // Get opponent properties
            List<StackPane> oppProps = new ArrayList<>();
            for (StackPane setStack : oppPropertySets.values()) {
                for (Node node : setStack.getChildren()) {
                    if (node instanceof StackPane) {
                        String userData = (String) node.getUserData();
                        if (userData != null && !userData.startsWith("HOUSE:") && !userData.startsWith("HOTEL:")) {
                            oppProps.add((StackPane) node);
                        }
                    }
                }
            }

            if (oppProps.isEmpty()) {
                showAlert("FORCE DEAL", "Rakipte mülk yok!");
                return;
            }

            // Choose my property to give - with friendly names
            List<String> myDisplayChoices = new ArrayList<>();
            Map<String, String> myDisplayToFile = new HashMap<>();
            for (StackPane prop : myProps) {
                String myFileName = (String) prop.getUserData();
                String displayName = getPropertyDisplayName(myFileName);
                myDisplayChoices.add(displayName);
                myDisplayToFile.put(displayName, myFileName);
            }
            javafx.scene.control.ChoiceDialog<String> myDialog = new javafx.scene.control.ChoiceDialog<>(
                    myDisplayChoices.get(0), myDisplayChoices);
            myDialog.setTitle("Force Deal - Senin Mülkün");
            myDialog.setHeaderText("Hangi mülkünü vermek istiyorsun?");
            Optional<String> myResult = myDialog.showAndWait();

            if (!myResult.isPresent())
                return;

            String myPropFile = myDisplayToFile.get(myResult.get());
            StackPane myProp = null;
            for (StackPane prop : myProps) {
                if (prop.getUserData().equals(myPropFile)) {
                    myProp = prop;
                    break;
                }
            }

            // Choose opponent property to take - with friendly names
            List<String> oppDisplayChoices = new ArrayList<>();
            Map<String, String> oppDisplayToFile = new HashMap<>();
            for (StackPane prop : oppProps) {
                String oppFileName = (String) prop.getUserData();
                String displayName = getPropertyDisplayName(oppFileName);
                oppDisplayChoices.add(displayName);
                oppDisplayToFile.put(displayName, oppFileName);
            }
            javafx.scene.control.ChoiceDialog<String> oppDialog = new javafx.scene.control.ChoiceDialog<>(
                    oppDisplayChoices.get(0), oppDisplayChoices);
            oppDialog.setTitle("Force Deal - Rakip Mülkü");
            oppDialog.setHeaderText("Rakipten hangi mülkü almak istiyorsun?");
            Optional<String> oppResult = oppDialog.showAndWait();

            if (!oppResult.isPresent())
                return;

            String oppPropFile = oppDisplayToFile.get(oppResult.get());
            StackPane oppProp = null;
            for (StackPane prop : oppProps) {
                if (prop.getUserData().equals(oppPropFile)) {
                    oppProp = prop;
                    break;
                }
            }

            // Execute the swap - send request first, wait for response
            if (myProp != null && oppProp != null) {
                // DON'T transfer yet - send request and wait for response
                pendingActionType = "forcedeal";
                pendingActionData = myPropFile + ":" + oppPropFile;
                showAlert("FORCE DEAL", "Takas isteği gönderildi... Rakip yanıt bekliyor.");
                try {
                    if (out != null)
                        out.writeUTF("ACTION_REQUEST:forcedeal:" + myPropFile + ":" + oppPropFile);
                } catch (IOException e) {
                }
            }
        } else if (lower.contains("doublerent")) {
            // Double Rent - Doubles the next payment you receive
            isDoublePaymentActive = true;
            showAlert("DOUBLE PAYMENT",
                    "Double Payment aktif edildi!\nRakipten alacağın bir sonraki ödeme 2 katına çıkacak.\n(Debt Collector veya Birthday kartı)");
            try {
                if (out != null)
                    out.writeUTF("ACTION:doublerent");
            } catch (IOException e) {
            }
        } else if (lower.contains("justsayno")) {
            // Just Say No - Can only be played defensively, not during your turn!
            showAlert("JUST SAY NO",
                    "Bu kart sadece savunma kartıdır!\nRakip aksiyon kartı oynadığında otomatik olarak kullanabilirsin.\nKendi turunda oynayamazsın!");
            // Return the card back to hand - don't consume the move
            movesPlayed--; // Undo move count since this wasn't a valid play
            createCard("Aksiyon", fileName, true); // Return to hand
        } else {
            showAlert("AKS�YON", "Bu aksiyon kartı henüz desteklenmiyor.");
        }

    }

    private StackPane selectOpponentProperty() {
        List<StackPane> allProps = new ArrayList<>();
        for (StackPane setStack : oppPropertySets.values()) {
            for (Node node : setStack.getChildren()) {
                if (node instanceof StackPane) {
                    String userData = (String) node.getUserData();
                    // Skip houses and hotels
                    if (userData != null && !userData.startsWith("HOUSE:") && !userData.startsWith("HOTEL:")) {
                        allProps.add((StackPane) node);
                    }
                }
            }
        }
        if (allProps.isEmpty()) {
            showAlert("HATA", "Rakipte mülk yok!");
            return null;
        }

        // Create user-friendly display names
        List<String> displayChoices = new ArrayList<>();
        Map<String, String> displayToFile = new HashMap<>();
        for (StackPane prop : allProps) {
            String fileName = (String) prop.getUserData();
            String displayName = getPropertyDisplayName(fileName);
            displayChoices.add(displayName);
            displayToFile.put(displayName, fileName);
        }

        javafx.scene.control.ChoiceDialog<String> dialog = new javafx.scene.control.ChoiceDialog<>(
                displayChoices.get(0), displayChoices);
        dialog.setTitle("M�lk Se�");
        dialog.setHeaderText("Rakipten hangi mülkü almak istiyorsun?");
        Optional<String> result = dialog.showAndWait();

        if (result.isPresent()) {
            String selectedFileName = displayToFile.get(result.get());
            for (StackPane prop : allProps) {
                if (prop.getUserData().equals(selectedFileName)) {
                    return prop;
                }
            }
        }
        return null;
    }

    private void transferProperty(StackPane property, boolean fromMe) {
        String fileName = (String) property.getUserData();
        String color = getCardColor(fileName);

        Map<String, StackPane> sourceMap = fromMe ? myPropertySets : oppPropertySets;
        StackPane sourceSet = sourceMap.get(color);
        if (sourceSet != null) {
            sourceSet.getChildren().remove(property);
        }

        Map<String, StackPane> targetMap = fromMe ? oppPropertySets : myPropertySets;
        StackPane targetSet = targetMap.get(color);

        if (targetSet == null) {
            targetSet = new StackPane();
            targetSet.setAlignment(Pos.TOP_CENTER);
            targetMap.put(color, targetSet);
            int r = fromMe ? 1 : 2;
            int c = fromMe ? ++oppPropertyCol : ++myPropertyCol;
            tableGrid.add(targetSet, c, r);
        }

        property.setTranslateY(targetSet.getChildren().size() * 25);
        property.setTranslateX(0);
        targetSet.getChildren().add(property);
        checkWin();
    }

    private int collectMoneyFromBank(StackPane bank, int amount) {
        int collected = 0;
        List<Node> toRemove = new ArrayList<>();
        for (Node node : bank.getChildren()) {
            if (collected >= amount)
                break;
            String fileName = (String) node.getUserData();
            int value = getMoneyValue(fileName);
            collected += value;
            toRemove.add(node);
            if (collected >= amount)
                break;
        }
        bank.getChildren().removeAll(toRemove);
        return Math.min(collected, amount);
    }

    private void addMoneyToBank(StackPane bank, int amount) {
        for (int i = 0; i < amount && i < 10; i++) {
            Image img = loadImg("para_1m.png");
            ImageView view = new ImageView(img);
            view.setFitWidth(80);
            view.setFitHeight(120);
            StackPane visual = new StackPane(view);
            visual.setUserData("para_1m.png");
            visual.setMouseTransparent(true);
            double shift = bank.getChildren().size() * 20;
            visual.setTranslateX(shift);
            bank.getChildren().add(visual);
        }
    }

    private int getMoneyValue(String fileName) {
        if (fileName.contains("10m"))
            return 10;
        if (fileName.contains("5m"))
            return 5;
        if (fileName.contains("4m"))
            return 4;
        if (fileName.contains("3m"))
            return 3;
        if (fileName.contains("2m"))
            return 2;
        if (fileName.contains("1m"))
            return 1;
        return 1;
    }

    // Helper: Check if a set has a house
    private boolean hasHouse(StackPane setStack) {
        for (Node node : setStack.getChildren()) {
            if (node.getUserData() != null && node.getUserData().toString().startsWith("HOUSE:")) {
                return true;
            }
        }
        return false;
    }

    // Helper: Check if a set has a hotel
    private boolean hasHotel(StackPane setStack) {
        for (Node node : setStack.getChildren()) {
            if (node.getUserData() != null && node.getUserData().toString().startsWith("HOTEL:")) {
                return true;
            }
        }
        return false;
    }

    // ========== VISUAL PAYMENT SELECTION SYSTEM ==========

    // Check if player has Just Say No card in hand
    private boolean hasJustSayNo() {
        for (Node node : playerHandBox.getChildren()) {
            if (node instanceof StackPane) {
                String userData = (String) node.getUserData();
                if (userData != null && userData.toLowerCase().contains("justsayno")) {
                    return true;
                }
            }
        }
        return false;
    }

    // Find and remove Just Say No card from hand
    private StackPane useJustSayNo() {
        for (Node node : playerHandBox.getChildren()) {
            if (node instanceof StackPane) {
                String userData = (String) node.getUserData();
                if (userData != null && userData.toLowerCase().contains("justsayno")) {
                    playerHandBox.getChildren().remove(node);
                    return (StackPane) node;
                }
            }
        }
        return null;
    }

    // Offer player chance to block with Just Say No
    private boolean offerJustSayNoBlock(String actionName) {
        if (!hasJustSayNo()) {
            return false;
        }

        javafx.scene.control.Alert alert = new javafx.scene.control.Alert(
                javafx.scene.control.Alert.AlertType.CONFIRMATION);
        alert.setTitle("JUST SAY NO");
        alert.setHeaderText("Rakip " + actionName + " oynadı!");
        alert.setContentText("Just Say No kart�n� kullanarak engellemek ister misin?");

        javafx.scene.control.ButtonType btnYes = new javafx.scene.control.ButtonType("Evet, Engelle!");
        javafx.scene.control.ButtonType btnNo = new javafx.scene.control.ButtonType("Hayır",
                javafx.scene.control.ButtonBar.ButtonData.CANCEL_CLOSE);

        alert.getButtonTypes().setAll(btnYes, btnNo);
        Optional<javafx.scene.control.ButtonType> result = alert.showAndWait();

        if (result.isPresent() && result.get() == btnYes) {
            useJustSayNo();
            showAlert("JUST SAY NO!", actionName + " engellendi!");
            // Notify opponent that their action was blocked
            try {
                if (out != null) {
                    out.writeUTF("ACTION:justsayno_block:" + actionName);
                }
            } catch (IOException e) {
            }
            return true;
        }
        return false;
    }

    // Handle incoming ACTION_REQUEST - opponent wants to do something, we can block
    // or accept
    private void handleIncomingActionRequest(String msg) {
        String[] parts = msg.split(":");
        if (parts.length < 2)
            return;
        String action = parts[1];

        // Sly Deal request - opponent wants to steal our property
        if (action.equals("slydeal") && parts.length >= 3) {
            String propFile = parts[2];
            if (offerJustSayNoBlock("SLY DEAL")) {
                return; // Blocked! (message already sent in offerJustSayNoBlock)
            }
            // Not blocked - transfer property and notify attacker to also transfer
            StackPane prop = findMyProperty(propFile);
            if (prop != null) {
                transferProperty(prop, true);
                showAlert("SLY DEAL", "Rakip mülkünü çaldı!");
            }
            try {
                if (out != null) {
                    out.writeUTF("ACTION_ACCEPT:slydeal:" + propFile);
                }
            } catch (IOException e) {
            }
        }
        // Deal Breaker request - opponent wants to steal our complete set
        else if (action.equals("dealbreaker") && parts.length >= 3) {
            String color = parts[2];
            if (offerJustSayNoBlock("DEAL BREAKER")) {
                return; // Blocked!
            }
            // Not blocked - transfer set and notify attacker
            StackPane setStack = myPropertySets.get(color);
            if (setStack != null) {
                List<Node> cards = new ArrayList<>(setStack.getChildren());
                for (Node card : cards) {
                    transferProperty((StackPane) card, true);
                }
                showAlert("DEAL BREAKER", "Rakip " + color + " setini �ald�!");
            }
            try {
                if (out != null) {
                    out.writeUTF("ACTION_ACCEPT:dealbreaker:" + color);
                }
            } catch (IOException e) {
            }
        }
        // Force Deal request - opponent wants to swap properties
        else if (action.equals("forcedeal") && parts.length >= 4) {
            String oppGives = parts[2]; // What opponent is giving us
            String oppTakes = parts[3]; // What opponent is taking from us
            if (offerJustSayNoBlock("FORCE DEAL")) {
                return; // Blocked!
            }
            // Not blocked - execute swap from our perspective
            StackPane myPropToLose = findMyProperty(oppTakes);
            StackPane oppPropToGain = findOpponentCard(oppGives);

            if (myPropToLose != null) {
                transferProperty(myPropToLose, true); // Give to opponent
            }
            if (oppPropToGain != null && oppPropToGain.getParent() != null) {
                String fileName = (String) oppPropToGain.getUserData();
                String color = getCardColor(fileName);

                Node parent = oppPropToGain.getParent();
                if (parent instanceof StackPane) {
                    ((StackPane) parent).getChildren().remove(oppPropToGain);
                }

                StackPane targetSet = myPropertySets.get(color);
                if (targetSet == null) {
                    targetSet = new StackPane();
                    targetSet.setAlignment(Pos.TOP_CENTER);
                    myPropertySets.put(color, targetSet);
                    int c = ++myPropertyCol;
                    tableGrid.add(targetSet, c, 2);
                }

                oppPropToGain.setTranslateY(targetSet.getChildren().size() * 25);
                oppPropToGain.setTranslateX(0);
                targetSet.getChildren().add(oppPropToGain);
            }
            showAlert("FORCE DEAL", "Rakip Force Deal oynadı! Mülkler takas edildi!");
            try {
                if (out != null) {
                    out.writeUTF("ACTION_ACCEPT:forcedeal:" + oppGives + ":" + oppTakes);
                }
            } catch (IOException e) {
            }
        }
    }

    // Handle ACTION_ACCEPT - opponent didn't block, execute our pending action
    private void handleActionAccepted(String msg) {
        String[] parts = msg.split(":");
        if (parts.length < 2)
            return;
        String action = parts[1];

        // Sly Deal accepted - transfer the property to us
        if (action.equals("slydeal") && parts.length >= 3) {
            String propFile = parts[2];
            StackPane prop = findOpponentCard(propFile);
            if (prop != null) {
                String fileName = (String) prop.getUserData();
                String color = getCardColor(fileName);

                // Remove from opponent
                Node parent = prop.getParent();
                if (parent instanceof StackPane) {
                    ((StackPane) parent).getChildren().remove(prop);
                }

                // Add to our side
                StackPane targetSet = myPropertySets.get(color);
                if (targetSet == null) {
                    targetSet = new StackPane();
                    targetSet.setAlignment(Pos.TOP_CENTER);
                    myPropertySets.put(color, targetSet);
                    int c = ++myPropertyCol;
                    tableGrid.add(targetSet, c, 2);
                }
                prop.setTranslateY(targetSet.getChildren().size() * 25);
                prop.setTranslateX(0);
                targetSet.getChildren().add(prop);
            }
            showAlert("SLY DEAL", "Mülk başarıyla çalındı!");
            pendingActionType = null;
            pendingActionData = null;
            checkWin();
        }
        // Deal Breaker accepted - transfer the set to us
        else if (action.equals("dealbreaker") && parts.length >= 3) {
            String color = parts[2];
            StackPane oppSetStack = oppPropertySets.get(color);
            if (oppSetStack != null) {
                List<Node> cards = new ArrayList<>(oppSetStack.getChildren());
                for (Node card : cards) {
                    if (card instanceof StackPane) {
                        StackPane cardPane = (StackPane) card;
                        String fileName = (String) cardPane.getUserData();
                        String cardColor = getCardColor(fileName);

                        oppSetStack.getChildren().remove(cardPane);

                        StackPane targetSet = myPropertySets.get(cardColor);
                        if (targetSet == null) {
                            targetSet = new StackPane();
                            targetSet.setAlignment(Pos.TOP_CENTER);
                            myPropertySets.put(cardColor, targetSet);
                            int c = ++myPropertyCol;
                            tableGrid.add(targetSet, c, 2);
                        }
                        cardPane.setTranslateY(targetSet.getChildren().size() * 25);
                        cardPane.setTranslateX(0);
                        targetSet.getChildren().add(cardPane);
                    }
                }
            }
            showAlert("DEAL BREAKER", color + " seti başarıyla çalındı!");
            pendingActionType = null;
            pendingActionData = null;
            checkWin();
        }
        // Force Deal accepted - execute the swap from our side
        else if (action.equals("forcedeal") && parts.length >= 4) {
            String myPropFile = parts[2]; // What we gave
            String oppPropFile = parts[3]; // What we took

            // Find and transfer our property to opponent
            StackPane myProp = findMyProperty(myPropFile);
            if (myProp != null) {
                transferProperty(myProp, true);
            }

            // Find and transfer opponent's property to us
            StackPane oppProp = findOpponentCard(oppPropFile);
            if (oppProp != null) {
                String fileName = (String) oppProp.getUserData();
                String color = getCardColor(fileName);

                Node parent = oppProp.getParent();
                if (parent instanceof StackPane) {
                    ((StackPane) parent).getChildren().remove(oppProp);
                }

                StackPane targetSet = myPropertySets.get(color);
                if (targetSet == null) {
                    targetSet = new StackPane();
                    targetSet.setAlignment(Pos.TOP_CENTER);
                    myPropertySets.put(color, targetSet);
                    int c = ++myPropertyCol;
                    tableGrid.add(targetSet, c, 2);
                }
                oppProp.setTranslateY(targetSet.getChildren().size() * 25);
                oppProp.setTranslateX(0);
                targetSet.getChildren().add(oppProp);
            }

            showAlert("FORCE DEAL", "Mülkler başarıyla takas edildi!");
            pendingActionType = null;
            pendingActionData = null;
            checkWin();
        }
    }

    // Network handler for incoming ACTION messages (PUBLIC - called from network
    // listener)
    public void handleIncomingAction(String msg) {
        String[] parts = msg.split(":");
        if (parts.length < 2)
            return;
        String action = parts[1];

        // Just Say No block notification - opponent blocked our action
        if (action.equals("justsayno_block") && parts.length >= 3) {
            String blockedAction = parts[2];
            showAlert("ENGELLENDI!", "Rakip Just Say No kullandı!\n" + blockedAction + " iptal edildi!");
            return;
        }

        // Pass Go - opponent drew 2 cards (non-blockable)
        if (action.equals("passgo")) {
            showAlert("RAK�P", "Rakip Pass Go oynadı (2 kart çekti).");
        }
        // Sly Deal - opponent stole a property (BLOCKABLE)
        else if (action.equals("slydeal") && parts.length >= 3) {
            if (offerJustSayNoBlock("SLY DEAL")) {
                return; // Blocked!
            }
            String propFile = parts[2];
            StackPane prop = findMyProperty(propFile);
            if (prop != null) {
                transferProperty(prop, true);
                showAlert("SLY DEAL", "Rakip mülkünü çaldı!");
            }
        }
        // Deal Breaker - opponent stole entire set (BLOCKABLE)
        else if (action.equals("dealbreaker") && parts.length >= 3) {
            if (offerJustSayNoBlock("DEAL BREAKER")) {
                return; // Blocked!
            }
            String color = parts[2];
            StackPane setStack = myPropertySets.get(color);
            if (setStack != null) {
                List<Node> cards = new ArrayList<>(setStack.getChildren());
                for (Node card : cards) {
                    transferProperty((StackPane) card, true);
                }
                showAlert("DEAL BREAKER", "Rakip " + color + " setini çaldı!");
            }
        }
        // Debt Collector - opponent requests 5M (BLOCKABLE)
        else if (action.equals("debt") && parts.length >= 3) {
            if (offerJustSayNoBlock("DEBT COLLECTOR")) {
                return; // Blocked!
            }
            int amount = Integer.parseInt(parts[2]);
            startPaymentMode(amount, "DEBT COLLECTOR");
        }
        // Birthday - opponent requests 2M (BLOCKABLE)
        else if (action.equals("birthday") && parts.length >= 3) {
            if (offerJustSayNoBlock("IT'S MY BIRTHDAY")) {
                return; // Blocked!
            }
            int amount = Integer.parseInt(parts[2]);
            startPaymentMode(amount, "IT'S MY BIRTHDAY");
        }
        // Payment received - opponent sent payment
        else if (action.equals("payment") && parts.length >= 3) {
            String[] cards = parts[2].split(",");
            int moneyReceived = 0;
            int propsReceived = 0;
            for (String cardFile : cards) {
                if (!cardFile.isEmpty()) {
                    String cardType = detectCardType(cardFile);
                    if (cardType.equals("Para")) {
                        // Money card - add to my bank
                        Image img = loadImg(cardFile);
                        ImageView view = new ImageView(img);
                        view.setFitWidth(80);
                        view.setFitHeight(120);
                        StackPane cardVisual = new StackPane(view);
                        cardVisual.setUserData(cardFile);
                        cardVisual.setMouseTransparent(true);
                        double shift = myBankStack.getChildren().size() * 20;
                        cardVisual.setTranslateX(shift);
                        myBankStack.getChildren().add(cardVisual);
                        moneyReceived++;
                    } else if (cardType.equals("Tapu")) {
                        // Property card - add to my property area
                        String color = getCardColor(cardFile);
                        Image img = loadImg(cardFile);
                        ImageView view = new ImageView(img);
                        view.setFitWidth(80);
                        view.setFitHeight(120);
                        StackPane cardVisual = new StackPane(view);
                        cardVisual.setUserData(cardFile);

                        StackPane targetSet = myPropertySets.get(color);
                        if (targetSet == null) {
                            targetSet = new StackPane();
                            targetSet.setAlignment(Pos.TOP_CENTER);
                            myPropertySets.put(color, targetSet);
                            int c = ++myPropertyCol;
                            tableGrid.add(targetSet, c, 2);
                        }
                        double offset = targetSet.getChildren().size() * 25;
                        cardVisual.setTranslateY(offset);
                        cardVisual.setTranslateX(0);
                        targetSet.getChildren().add(cardVisual);
                        propsReceived++;
                    }

                    // Also remove the card from opponent's visual display
                    StackPane oppCard = findOpponentCard(cardFile);
                    if (oppCard != null && oppCard.getParent() != null) {
                        Node parent = oppCard.getParent();
                        if (parent instanceof StackPane) {
                            ((StackPane) parent).getChildren().remove(oppCard);
                        }
                    }
                }
            }
            String message = "Rakip �demeyi yapt�!";
            if (moneyReceived > 0)
                message += "\n" + moneyReceived + " para kartı bankana eklendi.";
            if (propsReceived > 0)
                message += "\n" + propsReceived + " mülk kartı alanına eklendi.";
            showAlert("�DEME ALINDI", message);
        }
        // House - opponent added house
        else if (action.equals("house") && parts.length >= 3) {
            String color = parts[2];
            showAlert("RAK�P", "Rakip " + color + " setine ev ekledi!");
        }
        // Hotel - opponent added hotel
        else if (action.equals("hotel") && parts.length >= 3) {
            String color = parts[2];
            showAlert("RAK�P", "Rakip " + color + " setine otel ekledi!");
        }
        // Force Deal - opponent wants to swap properties (BLOCKABLE)
        else if (action.equals("forcedeal") && parts.length >= 4) {
            if (offerJustSayNoBlock("FORCE DEAL")) {
                return; // Blocked!
            }
            String oppGives = parts[2]; // What opponent is giving (my property that I'm losing)
            String oppTakes = parts[3]; // What opponent is taking (opponent's property that I'm gaining)

            // Find the properties
            StackPane myPropToLose = findMyProperty(oppTakes);
            StackPane oppPropToGain = findOpponentCard(oppGives);

            if (myPropToLose != null) {
                transferProperty(myPropToLose, true); // Give to opponent
            }
            if (oppPropToGain != null && oppPropToGain.getParent() != null) {
                // Transfer opponent's property to me
                String fileName = (String) oppPropToGain.getUserData();
                String color = getCardColor(fileName);

                // Remove from opponent's side
                Node parent = oppPropToGain.getParent();
                if (parent instanceof StackPane) {
                    ((StackPane) parent).getChildren().remove(oppPropToGain);
                }

                // Add to my side
                StackPane targetSet = myPropertySets.get(color);
                if (targetSet == null) {
                    targetSet = new StackPane();
                    targetSet.setAlignment(Pos.TOP_CENTER);
                    myPropertySets.put(color, targetSet);
                    int c = ++myPropertyCol;
                    tableGrid.add(targetSet, c, 2);
                }

                oppPropToGain.setTranslateY(targetSet.getChildren().size() * 25);
                oppPropToGain.setTranslateX(0);
                targetSet.getChildren().add(oppPropToGain);
            }
            showAlert("FORCE DEAL", "Rakip Force Deal oynadı! Mülkler takas edildi!");
        }
        // Double Rent - opponent activated double payment
        else if (action.equals("doublerent")) {
            showAlert("RAK�P", "Rakip Double Payment aktif etti!\nRakibe yapacağın ödeme 2 katına çıkacak!");
        }
    }

    // Find my property by filename
    private StackPane findMyProperty(String fileName) {
        for (StackPane setStack : myPropertySets.values()) {
            for (Node node : setStack.getChildren()) {
                if (node instanceof StackPane && fileName.equals(node.getUserData())) {
                    return (StackPane) node;
                }
            }
        }
        return null;
    }

    // Start payment mode - cards become clickable
    private void startPaymentMode(int amount, String reason) {
        // Check if double payment is active
        if (isDoublePaymentActive) {
            amount = amount * 2;
            isDoublePaymentActive = false; // Reset flag
            showAlert("DOUBLE PAYMENT!", "Ödeme miktarı 2 katına çıktı! Ödenecek: " + amount + "M");
        }

        isPaymentMode = true;
        paymentAmountNeeded = amount;
        paymentAmountSelected = 0;
        selectedPaymentCards.clear();

        // Make all cards clickable with green border
        makeCardsClickableForPayment();

        showAlert(reason, "Rakip " + amount + "M talep etti!\nKartlarına tıklayarak Öde (Yeşil kenarlı kartlar)");
    }

    // Make all my cards clickable and highlighted
    private void makeCardsClickableForPayment() {
        // Bank cards
        for (Node node : myBankStack.getChildren()) {
            if (node instanceof StackPane) {
                StackPane card = (StackPane) node;
                card.setMouseTransparent(false); // Make clickable!
                card.setStyle("-fx-border-color: lime; -fx-border-width: 3; -fx-cursor: hand;");
                card.setOnMouseClicked(e -> selectCardForPayment(card));
            }
        }

        // NOTE: Hand cards are NOT included in payment options!
        // Players can only pay with bank cards and properties on the table.

        // Properties (but not house/hotel)
        for (StackPane setStack : myPropertySets.values()) {
            for (Node node : setStack.getChildren()) {
                if (node instanceof StackPane) {
                    StackPane card = (StackPane) node;
                    String userData = (String) card.getUserData();
                    if (userData != null && !userData.startsWith("HOUSE:") && !userData.startsWith("HOTEL:")) {
                        card.setStyle("-fx-border-color: lime; -fx-border-width: 3; -fx-cursor: hand;");
                        card.setOnMouseClicked(e -> selectCardForPayment(card));
                    }
                }
            }
        }
    }

    // Player clicks a card to add to payment
    private void selectCardForPayment(StackPane card) {
        if (!isPaymentMode)
            return;

        String fileName = (String) card.getUserData();
        int value = getCardValue(fileName);

        // Add to selection
        selectedPaymentCards.add(card);
        paymentAmountSelected += value;

        // Visual feedback - turn red
        card.setStyle("-fx-border-color: red; -fx-border-width: 3;");
        card.setOnMouseClicked(null); // Disable further clicks

        // Show progress
        System.out.println("Se�ilen: " + paymentAmountSelected + "M / " + paymentAmountNeeded + "M");

        // Check if enough
        if (paymentAmountSelected >= paymentAmountNeeded) {
            finishPayment();
        }
    }

    // Payment complete - send to opponent
    private void finishPayment() {
        // Build payment message
        StringBuilder cardList = new StringBuilder();
        for (StackPane card : selectedPaymentCards) {
            String fileName = (String) card.getUserData();
            cardList.append(fileName).append(",");

            // Remove from my side
            Node parent = card.getParent();
            if (parent instanceof StackPane) {
                ((StackPane) parent).getChildren().remove(card);
            } else if (parent instanceof HBox) {
                ((HBox) parent).getChildren().remove(card);
            }
        }

        // Send to opponent
        try {
            if (out != null) {
                out.writeUTF("ACTION:payment:" + cardList.toString());
            }
        } catch (IOException e) {
        }

        // Reset payment mode
        endPaymentMode();

        showAlert("ÖDEME TAMAMLANDI", paymentAmountSelected + "M Ödeme yapıldı!");
    }

    // End payment mode - remove highlights and RESTORE click handlers
    private void endPaymentMode() {
        isPaymentMode = false;
        paymentAmountNeeded = 0;
        paymentAmountSelected = 0;
        selectedPaymentCards.clear();

        // Remove highlights from bank
        for (Node node : myBankStack.getChildren()) {
            if (node instanceof StackPane) {
                StackPane card = (StackPane) node;
                card.setStyle("");
                card.setMouseTransparent(true);
                card.setOnMouseClicked(null);
            }
        }

        // RESTORE click handlers for hand cards
        for (Node node : playerHandBox.getChildren()) {
            if (node instanceof StackPane) {
                StackPane card = (StackPane) node;
                card.setStyle("");
                String fileName = (String) card.getUserData();
                card.setOnMouseClicked(e -> {
                    if (isPaymentMode) {
                        selectCardForPayment(card);
                        return;
                    }
                    if (!isMyTurn || isGameOver)
                        return;
                    if (movesPlayed >= MAX_MOVES) {
                        showAlert("HAMLE BİTTİ", "Max 3 hamle!");
                        return;
                    }
                    try {
                        String type = detectCardType(fileName);
                        if (type.equals("Aksiyon")) {
                            playerHandBox.getChildren().remove(card);
                            handleActionCard(fileName);
                            movesPlayed++;
                            updateTurnBtn();
                        } else {
                            if (out != null)
                                out.writeUTF(fileName);
                            playCard(card, type, true);
                            movesPlayed++;
                            updateTurnBtn();
                            checkWin();
                        }
                    } catch (Exception ex) {
                    }
                });
            }
        }

        // Remove highlights from properties
        for (StackPane setStack : myPropertySets.values()) {
            for (Node node : setStack.getChildren()) {
                if (node instanceof StackPane) {
                    StackPane card = (StackPane) node;
                    card.setStyle("");
                    card.setOnMouseClicked(null);
                }
            }
        }
    }

    // Get card value for payment
    private int getCardValue(String fileName) {
        if (fileName.contains("para") || fileName.contains("m.png")) {
            return getMoneyValue(fileName);
        }
        if (fileName.contains("_"))
            return 3; // Properties
        if (fileName.contains("action"))
            return 3; // Action cards
        return 1;
    }

    // Find opponent's card
    private StackPane findOpponentCard(String fileName) {
        // Check opponent's bank
        for (Node node : oppBankStack.getChildren()) {
            if (fileName.equals(node.getUserData())) {
                return (StackPane) node;
            }
        }

        // Check opponent's hand
        for (Node node : opponentHandBox.getChildren()) {
            if (fileName.equals(node.getUserData())) {
                return (StackPane) node;
            }
        }

        // Check opponent's properties
        for (StackPane setStack : oppPropertySets.values()) {
            for (Node node : setStack.getChildren()) {
                if (fileName.equals(node.getUserData())) {
                    return (StackPane) node;
                }
            }
        }

        return null;
    }

    // Transfer card from opponent to my bank
    private void transferCardToMyBank(StackPane card) {
        Node parent = card.getParent();
        if (parent instanceof StackPane) {
            ((StackPane) parent).getChildren().remove(card);
        } else if (parent instanceof HBox) {
            ((HBox) parent).getChildren().remove(card);
        }

        card.setMouseTransparent(true);
        double shift = myBankStack.getChildren().size() * 20;
        card.setTranslateX(shift);
        card.setTranslateY(0);
        myBankStack.getChildren().add(card);
    }
}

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

    // Properties grouped by color
    private Map<String, StackPane> myPropertySets = new HashMap<>();
    private Map<String, StackPane> oppPropertySets = new HashMap<>();

    // Bank areas
    private StackPane myBankStack = new StackPane();
    private StackPane oppBankStack = new StackPane();


    private Label deckLabel = new Label();  // Shows card count


    //  Network & Game State
    private Socket socket;
    private DataOutputStream out;
    private DataInputStream in;
    private boolean isMyTurn = false;
    private boolean isGameOver = false;
    private boolean isDiscardMode = false; // Kart atma zorunluluğu modu

    // Counters & Limits
    private int movesPlayed = 0;
    private final int MAX_MOVES = 3;
    private final int MAX_HAND_SIZE = 7;
    private int myPropertyCol = 1;
    private int oppPropertyCol = 1;

    //  Deck Visuals
    private List<String> deck = new ArrayList<>();
    private StackPane drawDeckStack = new StackPane();
    private StackPane discardPileStack = new StackPane();

    // Payment Logic
    private boolean isPaymentMode = false;
    private int paymentAmountNeeded = 0;
    private int paymentAmountSelected = 0;
    private List<StackPane> selectedPaymentCards = new ArrayList<>();


    // Just Say No Logic
    private String pendingActionType = null;
    private String pendingActionData = null;

     // First Turn Check
    private boolean isFirstTurn = true;
    private boolean opponentFirstTurn = true;

    // Player names
    private String myName = "Me";
    private String opponentName = "Opponent";

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        // Get player name from login
        myName = org.example.LoginController.myPlayerName;

        setupTable();
        prepareDeck();
        dealInitialHand();


        for (int i = 0; i < 5; i++)
            createCard("Kapali", "arka.png", false);

        finishTurnBtn.setDisable(true);
        connectToServer();

        // Load CSS style file
        Platform.runLater(() -> {
            if (tableGrid.getScene() != null) {
                tableGrid.getScene().getStylesheets().add(getClass().getResource("/style.css").toExternalForm());
            }
        });
    }


    private void setMyTurn(boolean t) {
        isMyTurn = t;
        tableGrid.getStyleClass().removeAll("turn-active", "turn-inactive");  // Clean old styles

        if (t) {
            movesPlayed = 0;
            finishTurnBtn.setDisable(false);
            updateTurnBtn();
            playerHandBox.setOpacity(1);

            // Visual: Green border & Lift hand
            tableGrid.getStyleClass().add("turn-active");
            playerHandBox.setTranslateY(-10);

        } else {
            finishTurnBtn.setDisable(true);
            finishTurnBtn.setText("WAITING (" + opponentName + " is playing...)");
            playerHandBox.setOpacity(0.6);

            // Visual: Red border & Drop hand
            tableGrid.getStyleClass().add("turn-inactive");
            playerHandBox.setTranslateY(0);
        }
    }

    private void updateTurnBtn() {
        finishTurnBtn.setText("END TURN (" + (MAX_MOVES - movesPlayed) + ")");
    }

    // Opponent Move Handling
    private void handleIncomingMove(String fileName) {
        String type = detectCardType(fileName);
        Image img = loadImg(fileName);
        ImageView view = new ImageView(img);
        view.setFitWidth(80);
        view.setFitHeight(120);
        StackPane visual = new StackPane(view);
        visual.setUserData(fileName);

        playCard(visual, type, false);

        if (!opponentHandBox.getChildren().isEmpty()) {
            opponentHandBox.getChildren().remove(0);
        }
    }

    //Game Over & Win Check
    private void showGameOverAlert(String t, String m) {
        isGameOver = true;
        finishTurnBtn.setDisable(true);
        Alert a = new Alert(Alert.AlertType.INFORMATION);
        a.setTitle("Game Over");
        a.setHeaderText(t);
        a.setContentText(m);
        a.show();
    }

    // checkWin
    private void checkWin() {
        int wins = 0;
        for (String c : myPropertySets.keySet()) {
            if (myPropertySets.get(c).getChildren().size() >= getFullSetSize(c)) {
                wins++;
            }
        }
        // Win Condition: 3 Full Sets
        if (wins >= 3) {
            showGameOverAlert("YOU WON!", "Congratulations " + myName + "! You collected 3 full sets.");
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
            System.out.println("Winner saved: " + winner);
        } catch (Exception e) {
            System.out.println("Error saving winner: " + e.getMessage());
        }
    }

    // --- Server Connection & Game Loop ---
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
                            System.out.println("Opponent Name: " + opponentName);
                            return;
                        }

                        if (msg.equals("KOMUT_BASLA")) {
                            setMyTurn(true);
                            System.out.println("Game Start - I am Player 1 (No Draw).");
                            isFirstTurn = false;
                        } else if (msg.equals("KOMUT_BEKLE")) {
                            setMyTurn(false);
                        } else if (msg.equals("KOMUT_TUR_DEVRET")) {
                            setMyTurn(true);
                            long cardsInHand = playerHandBox.getChildren().stream()
                                    .filter(node -> node instanceof StackPane)
                                    .count();

                            System.out.println("TURN START. Cards in Hand: " + cardsInHand);

                            if (isFirstTurn) {
                                // First turn of the game: Do not draw any cards
                                System.out.println("First turn - Skipping draw.");
                                isFirstTurn = false;
                            } else if (cardsInHand == 0) {
                                // IF HAND IS EMPTY: Draw 5 Cards
                                System.out.println("Hand empty! Drawing 5 cards...");
                                for (int i = 0; i < 5; i++) drawCard();
                            } else {
                                // IF HAND HAS CARDS: Draw 2 Cards
                                System.out.println("Hand not empty. Drawing 2 cards...");
                                drawCard();
                                drawCard();
                            }

                           /* int cardsInHand  = playerHandBox.getChildren().size();
                            System.out.println("Turn Started. Cards: " + cardsInHand + ", First Turn: " + isFirstTurn);

                            if (isFirstTurn) {
                                // First turn - don't draw cards, just start playing
                                System.out.println("First turn - Skipping draw.");
                                isFirstTurn = false;
                            } else if (cardsInHand == 0) {
                                System.out.println("Hand empty! Drawing 5 cards...");
                                for (int i = 0; i < 5; i++)
                                    drawCard();
                            } else {
                                System.out.println("Drawing 2 cards...");
                                drawCard();
                                drawCard();
                            } */

                        } else if (msg.equals("KOMUT_KAZANDIM")) {
                            showGameOverAlert("YOU LOST", "Opponent won the game.");
                        } else if (msg.startsWith("ACTION_REQUEST:")) {
                            handleIncomingActionRequest(msg);
                        } else if (msg.startsWith("ACTION_ACCEPT:")) {
                            handleActionAccepted(msg);
                        } else if (msg.startsWith("ACTION:")) {
                            handleIncomingAction(msg);
                        } else {
                            if (isMyTurn)
                                return;
                            handleIncomingMove(msg);
                        }
                    });
                }
            } catch (IOException e) {
                handleConnectionError("Unable to connect to server or connection lost.");
            }
        }).start();
    }

    private void playCard(StackPane cardVisual, String cardName, boolean isMyTurn) {
        if (cardVisual.getParent() != null) {
            if (cardVisual.getParent() instanceof Pane) {
                ((Pane) cardVisual.getParent()).getChildren().remove(cardVisual);
            }
        }
        // 2. Determine Card Type: Money/Action (Bank) vs Property
        if (cardName.equals("Para") || cardName.equals("Aksiyon")) {
            addBankHoverEffect(cardVisual);
            StackPane targetBank = isMyTurn ? myBankStack : oppBankStack;

            // SAFETY CHECK: Prevent adding if card is already in the bank
            if (!targetBank.getChildren().contains(cardVisual)) {
                double shift = targetBank.getChildren().size() * 35;
                cardVisual.setTranslateX(shift);
                targetBank.getChildren().add(cardVisual);
            }
        } else {
            String fileName = (String) cardVisual.getUserData();
            String color = getCardColor(fileName);
            Map<String, StackPane> targetMap = isMyTurn ? myPropertySets : oppPropertySets;
            StackPane setStack = targetMap.get(color);

            if (setStack == null) {
                setStack = new StackPane();
                setStack.setAlignment(Pos.TOP_CENTER);
                targetMap.put(color, setStack);
                int r = isMyTurn ? 3 : 1;
                int c = isMyTurn ? ++myPropertyCol : ++oppPropertyCol;
                tableGrid.add(setStack, c, r);
            }

            // SAFETY CHECK: Prevent adding if card is already in the set
            if (!setStack.getChildren().contains(cardVisual)) {
                double offset = setStack.getChildren().size() * 35;
                cardVisual.setTranslateY(offset);
                cardVisual.setTranslateX(0);
                setStack.getChildren().add(cardVisual);
            }
        }
    }
    private void createCard(String name, String fileName, boolean isMine) {
       Image img = loadImg(fileName);
       ImageView view = new ImageView(img);
       view.setFitWidth(85);
       view.setFitHeight(125);

        // --- SHADOW EFFECT ---
       javafx.scene.effect.DropShadow shadow = new javafx.scene.effect.DropShadow();
       shadow.setColor(Color.BLACK);
       shadow.setRadius(10);
       view.setEffect(shadow);

       StackPane visual = new StackPane(view);
       visual.setUserData(fileName);

       if (isMine) {
           // --- MOUSE HOVER EFFECT (GROWTH) ---
           visual.setOnMouseEntered(e -> {
               visual.setViewOrder(-50);
               visual.setScaleX(1.2);
               visual.setScaleY(1.2);
               visual.setTranslateY(-40);
           });

           visual.setOnMouseExited(e -> {
               visual.setViewOrder(0);
               visual.setScaleX(1.0);
               visual.setScaleY(1.0);
               visual.setTranslateY(0);
           });

           // --- CLICK HANDLER (SINGLE DEFINITION) ---
           visual.setOnMouseClicked(e -> {

               if (isPaymentMode) { selectCardForPayment(visual); return; }
               if (isDiscardMode) { discardCardToTrash(visual); return; }


               if (!isMyTurn || isGameOver) return;
               if (movesPlayed >= MAX_MOVES) {
                   showAlert("NO MOVES LEFT", "You used all 3 moves!");
                   return;
               }

               // IMPORTANT: Disable click immediately to prevent double-clicks
               visual.setOnMouseClicked(null);

               try {
                   String type = detectCardType(fileName);

                   if (type.equals("Aksiyon")) {
                       playerHandBox.getChildren().remove(visual);
                       handleActionCard(fileName);
                       movesPlayed++;
                       updateTurnBtn();
                   } else {
                       if (out != null) out.writeUTF(fileName);
                       playCard(visual, type, true);
                       movesPlayed++;
                       updateTurnBtn();
                       checkWin();
                   }

               } catch (IOException ioEx) {
                   handleConnectionError("Connection to server lost.");
               } catch (Exception runtimeEx) {
                   System.out.println("Ignored error: " + runtimeEx.getMessage());
               }
           });

           playerHandBox.getChildren().add(visual);
       } else {
           opponentHandBox.getChildren().add(visual);
       }
   }
    // Draws a card from the deck. If deck is empty, reshuffles.
    private void drawCard() {
        if (deck.isEmpty()) {
            System.out.println("⚠️ Deck is empty! Reshuffling new deck...");
            prepareDeck();
        }
        // 2. Standard Draw Operation
        String f = deck.remove(0);
        createCard(detectCardType(f), f, true);
        if (deckLabel != null) deckLabel.setText("DECK (" + deck.size() + ")");
    }

    private Image loadImg(String name) {
        try {
            if (getClass().getResourceAsStream("/" + name) == null) {
                System.out.println("IMAGE MISSING: " + name);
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
    // Generates a user-friendly English display name from filename
    private String getPropertyDisplayName(String fileName) {
        if (fileName == null) return "Unknown";

        String lower = fileName.toLowerCase().replace(".png", "").replace("_", " ");
        String colorEn = "";

        // Map filename parts to English Color Names
        if (lower.contains("blue") && !lower.contains("light"))
            colorEn = "Dark Blue";
        else if (lower.contains("light") || lower.contains("oriental") || lower.contains("connecticut") || lower.contains("vermont"))
            colorEn = "Light Blue";
        else if (lower.contains("brown") || lower.contains("baltic") || lower.contains("mediterranean"))
            colorEn = "Brown";
        else if (lower.contains("green"))
            colorEn = "Green";
        else if (lower.contains("yellow"))
            colorEn = "Yellow";
        else if (lower.contains("red"))
            colorEn = "Red";
        else if (lower.contains("orange"))
            colorEn = "Orange";
        else if (lower.contains("pink"))
            colorEn = "Pink";
        else if (lower.contains("railroad"))
            colorEn = "Railroad";
        else if (lower.contains("utility") || lower.contains("electric") || lower.contains("water"))
            colorEn = "Utility";

        // Extract Property Name
        String propName = fileName.replace(".png", "");
        // Remove color prefix (e.g., "blue_boardwalk" -> "boardwalk")
        propName = propName.replaceAll("^(blue|brown|green|yellow|red|orange|pink|lightblue|railroad|utility)_", "");

        // Capitalize first letter
        if (propName.length() > 0) {
            propName = propName.substring(0, 1).toUpperCase() + propName.substring(1);
        }

        if (colorEn.isEmpty()) {
            return propName;
        }
        return colorEn + " - " + propName;
    }
    // --- UI Helpers ---

    // Converts internal color codes (e.g., "DARK_BLUE") to English display names
    private String getColorDisplayName(String colorCode) {
        if (colorCode == null) return "Unknown";

        switch (colorCode.toUpperCase()) {
            case "DARK_BLUE":
                return "Dark Blue";
            case "LIGHT_BLUE":
                return "Light Blue";
            case "BROWN":
                return "Brown";
            case "GREEN":
                return "Green";
            case "YELLOW":
                return "Yellow";
            case "RED":
                return "Red";
            case "ORANGE":
                return "Orange";
            case "PINK":
                return "Pink";
            case "STATION":
                return "Railroad";
            case "UTILITY":
                return "Utility";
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
            int excessCards = playerHandBox.getChildren().size() - MAX_HAND_SIZE;

            showAlert("HAND LIMIT EXCEEDED",
                    "You have more than 7 cards.\nYou must discard " + excessCards + " cards to end your turn.");

            isDiscardMode = true;

            playerHandBox.setStyle("-fx-border-color: #e74c3c; -fx-border-width: 3; -fx-border-radius: 10; -fx-background-color: rgba(231, 76, 60, 0.1);");
            return;
        }

        try {
            out.writeUTF("KOMUT_TUR_DEVRET");
            setMyTurn(false);
            isDiscardMode = false;
            playerHandBox.setStyle("");

            if (opponentFirstTurn) {
                opponentFirstTurn = false;
            } else {
                createCard("Kapalı", "arka.png", false);
                createCard("Kapalı", "arka.png", false);
            }
        } catch (IOException e) {
            handleConnectionError("communication error");
        }
    }

    private void setupTable() {
        if (tableGrid.getScene() != null) {
            tableGrid.getScene().getStylesheets().add(getClass().getResource("/style.css").toExternalForm());
        }

        // 1. General Table Settings
        tableGrid.getStyleClass().add("game-table");
        tableGrid.setVgap(15);
        tableGrid.setHgap(15);
        tableGrid.setPadding(new Insets(20));
        tableGrid.setAlignment(Pos.CENTER);

        // 2. Column Constraints (Responsive)
        tableGrid.getColumnConstraints().clear();


        ColumnConstraints bankCol = new ColumnConstraints();
        bankCol.setPercentWidth(27);


        tableGrid.getColumnConstraints().add(bankCol);

        for (int i = 0; i < 7; i++) {
            ColumnConstraints propCol = new ColumnConstraints();
            propCol.setPercentWidth(10.4);
            tableGrid.getColumnConstraints().add(propCol);
        }


        tableGrid.getRowConstraints().clear();

        RowConstraints handRow = new RowConstraints(); handRow.setPercentHeight(22);
        RowConstraints propRow = new RowConstraints(); propRow.setPercentHeight(18);
        RowConstraints deckRow = new RowConstraints(); deckRow.setPercentHeight(20);

        tableGrid.getRowConstraints().addAll(handRow, propRow, deckRow, propRow, handRow);

        // --- 4. RAKİP BÖLGESİ (ÜST - Row 0) ---
        // Rakip Banka (Sol Üst Köşe)
        Label lblOpp = new Label("OPPONENT BANK");
        lblOpp.setTextFill(Color.web("#e74c3c"));
        lblOpp.getStyleClass().add("label-header");

        VBox oppBankBox = new VBox(5, lblOpp, oppBankStack);
        oppBankBox.setAlignment(Pos.TOP_CENTER);
        oppBankBox.getStyleClass().add("zone-box");
        tableGrid.add(oppBankBox, 0, 0);


        if(opponentHandBox.getParent() != null) ((Pane)opponentHandBox.getParent()).getChildren().remove(opponentHandBox);
        opponentHandBox.setAlignment(Pos.TOP_CENTER);
        opponentHandBox.setSpacing(-50);


        HBox oppHandContainer = new HBox(opponentHandBox);
        oppHandContainer.setAlignment(Pos.TOP_CENTER);
        oppHandContainer.getStyleClass().add("zone-box");
        tableGrid.add(oppHandContainer, 1, 0, 7, 1); // Span 7 sütun

// --- 5. CENTER AREA (DECK - Row 2) ---
        setupDeckVisuals();


        Label lblMe = new Label("MY BANK");
        lblMe.setTextFill(Color.web("#f1c40f"));
        lblMe.getStyleClass().add("label-header");

        VBox myBankBox = new VBox(5, myBankStack, lblMe);
        myBankBox.setAlignment(Pos.BOTTOM_CENTER);
        myBankBox.getStyleClass().add("zone-box");
        tableGrid.add(myBankBox, 0, 4);


        if(playerHandBox.getParent() != null) ((Pane)playerHandBox.getParent()).getChildren().remove(playerHandBox);
        playerHandBox.setAlignment(Pos.BOTTOM_CENTER);
        playerHandBox.setSpacing(-50);


        HBox myHandContainer = new HBox(playerHandBox);
        myHandContainer.setAlignment(Pos.BOTTOM_CENTER);
        myHandContainer.setStyle("-fx-background-color: rgba(0,0,0,0.2); -fx-background-radius: 15 15 0 0;");
        tableGrid.add(myHandContainer, 1, 4, 7, 1);
    }

    private void setupDeckVisuals() {
        // 1. Deck Image Setup
        ImageView deckView = new ImageView(loadImg("arka.png"));
        deckView.setFitWidth(90);
        deckView.setFitHeight(130);


        javafx.scene.effect.DropShadow shadow = new javafx.scene.effect.DropShadow();
        shadow.setColor(Color.BLACK);
        shadow.setRadius(10);
        deckView.setEffect(shadow);

        drawDeckStack.getChildren().clear();
        drawDeckStack.getChildren().add(deckView);
        drawDeckStack.setStyle("-fx-cursor: hand;");


        drawDeckStack.setOnMouseEntered(e -> {

            javafx.scene.effect.DropShadow glow = new javafx.scene.effect.DropShadow();
            glow.setColor(Color.GOLD);
            glow.setWidth(30);
            glow.setHeight(30);
            deckView.setEffect(glow);


            drawDeckStack.setScaleX(1.05);
            drawDeckStack.setScaleY(1.05);
        });

        drawDeckStack.setOnMouseExited(e -> {
            deckView.setEffect(shadow);
            drawDeckStack.setScaleX(1.0);
            drawDeckStack.setScaleY(1.0);
        });

        drawDeckStack.setOnMouseClicked(e -> {
            javafx.animation.ScaleTransition st = new javafx.animation.ScaleTransition(javafx.util.Duration.millis(100), drawDeckStack);
            st.setFromX(1.05); st.setFromY(1.05);
            st.setToX(0.9); st.setToY(0.9);
            st.setAutoReverse(true);
            st.setCycleCount(2);
            st.play();
        });


        deckLabel.setText("DECK (" + deck.size() + ")");
        deckLabel.setTextFill(Color.LIGHTGRAY);
        deckLabel.setFont(Font.font("Segoe UI", FontWeight.BOLD, 12));

        VBox deckBox = new VBox(5, drawDeckStack, deckLabel);
        deckBox.setAlignment(Pos.CENTER);

        Label lblDiscard = new Label("TRASH");
        lblDiscard.setTextFill(Color.web("#7f8c8d"));
        lblDiscard.setFont(Font.font("Segoe UI", FontWeight.BOLD, 10));

        discardPileStack.getStyleClass().add("deck-area");
        discardPileStack.setPrefSize(90, 130);

        VBox discardBox = new VBox(5, discardPileStack, lblDiscard);
        discardBox.setAlignment(Pos.CENTER);

        HBox centerArea = new HBox(40, deckBox, discardBox);
        centerArea.setAlignment(Pos.CENTER);

        tableGrid.add(centerArea, 2, 2, 4, 1);
    }
    private void dealInitialHand() {
        for (int i = 0; i < 5; i++)
            drawCard();
    }

    private void prepareDeck() {
        deck.clear();
        //MONEY
        addCardsToDeck("para_10m.png", 1);
        addCardsToDeck("para_5m.png", 2);
        addCardsToDeck("para_4m.png", 3);
        addCardsToDeck("para_3m.png", 4);
        addCardsToDeck("para_2m.png", 7);
        addCardsToDeck("para_1m.png", 10);
        //PROPORTIES
        addCardsToDeck("blue_boardwalk.png", 2);
        addCardsToDeck("blue_parkplace.png", 1);
        addCardsToDeck("brown_baltic.png", 1);
        addCardsToDeck("brown_mediterranean.png", 1);
        addCardsToDeck("green_pacific.png", 2);
        addCardsToDeck("green_carolina.png", 2);
        addCardsToDeck("green_pennsylvania.png", 2);
        addCardsToDeck("yellow_atlantic.png", 2);
        addCardsToDeck("yellow_ventnor.png", 2);
        addCardsToDeck("yellow_marvin.png", 2);
        addCardsToDeck("red_indiana.png", 2);
        addCardsToDeck("red_illinois.png", 2);
        addCardsToDeck("red_kentucky.png", 2);
        addCardsToDeck("orange_newyork.png", 2);
        addCardsToDeck("orange_tennessee.png", 2);
        addCardsToDeck("orange_stjames.png", 1);
        addCardsToDeck("pink_stcharles.png", 2);
        addCardsToDeck("pink_virginia.png", 2);
        addCardsToDeck("pink_states.png", 1);
        addCardsToDeck("lightblue_oriental.png", 1);
        addCardsToDeck("lightblue_vermont.png", 2);
        addCardsToDeck("lightblue_connecticut.png", 2);
        addCardsToDeck("railroad_bo.png", 3);
        addCardsToDeck("railroad_short.png", 2);
        addCardsToDeck("railroad_reading.png", 1);
        addCardsToDeck("railroad_penn.png", 2);
        addCardsToDeck("utility_electric.png", 2);
        addCardsToDeck("utility_water.png", 2);
        // ACTION
        addCardsToDeck("action_dealbreaker.png", 2);
        addCardsToDeck("action_justsayno.png", 3);
        addCardsToDeck("action_slydeal.png", 3);
        addCardsToDeck("action_forcedeal.png", 3);
        addCardsToDeck("action_debtcollector.png", 3);
        addCardsToDeck("action_itsmybirthday.png", 3);
        addCardsToDeck("action_passgo.png", 5);
        addCardsToDeck("action_house.png", 3);
        addCardsToDeck("action_hotel.png", 2);
        addCardsToDeck("action_rent.png", 8);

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
    // --- RENT CALCULATION ENGINE ---
    private int calculateRent(String color) {
        if (!myPropertySets.containsKey(color)) return 0;

        StackPane setStack = myPropertySets.get(color);
        int count = 0;
        boolean hasHouse = false;
        boolean hasHotel = false;


        for (Node n : setStack.getChildren()) {
            String data = (String) n.getUserData();
            if (data != null) {
                if (data.startsWith("HOUSE:")) hasHouse = true;
                else if (data.startsWith("HOTEL:")) hasHotel = true;
                else count++;
            }
        }

        if (count == 0) return 0; // No deeds means no rent

        // Base Rent Values
        int rent = 0;
        switch (color) {
            case "DARK_BLUE":
                rent = (count >= 2) ? 8 : 3; break;
            case "BROWN":
                rent = (count >= 2) ? 2 : 1; break;
            case "UTILITY":
                rent = (count >= 2) ? 2 : 1; break;
            case "GREEN":
                if (count == 1) rent = 2; else if (count == 2) rent = 4; else rent = 7; break;
            case "YELLOW":
                if (count == 1) rent = 2; else if (count == 2) rent = 4; else rent = 6; break;
            case "RED":
                if (count == 1) rent = 2; else if (count == 2) rent = 3; else rent = 6; break;
            case "ORANGE":
                if (count == 1) rent = 1; else if (count == 2) rent = 3; else rent = 5; break;
            case "PINK":
                if (count == 1) rent = 1; else if (count == 2) rent = 2; else rent = 4; break;
            case "LIGHT_BLUE":
                if (count == 1) rent = 1; else if (count == 2) rent = 2; else rent = 3; break;
            case "STATION":
                rent = count; break;
            default: rent = 1 * count; break;
        }

        // House & Hotel Bonuses
        if (hasHouse) rent += 3;
        if (hasHotel) rent += 4;

        return rent;
    }
    // --- ACTION CARD LOGIC ---
    private void handleActionCard(String fileName) {
        String lower = fileName.toLowerCase();

        // 1. RENT CARD
        if (lower.contains("rent")) {
            List<String> myColors = new ArrayList<>();
            for(String c : myPropertySets.keySet()) {
                if(!myPropertySets.get(c).getChildren().isEmpty()) {
                    myColors.add(c);
                }
            }
            if (myColors.isEmpty()) {
                showAlert("ERROR", "You have no properties to charge rent!");
                movesPlayed--;
                createCard("Aksiyon", fileName, true);
            } else {
                List<String> displayChoices = new ArrayList<>();
                Map<String, String> displayToColor = new HashMap<>();

                for (String c : myColors) {
                    String name = getColorDisplayName(c);
                    displayChoices.add(name);
                    displayToColor.put(name, c);
                }

                javafx.scene.control.ChoiceDialog<String> dialog = new javafx.scene.control.ChoiceDialog<>(displayChoices.get(0), displayChoices);
                dialog.setTitle("RENT TIME");
                dialog.setHeaderText("Which color rent do you want to charge?");
                Optional<String> result = dialog.showAndWait();

                if (result.isPresent()) {
                    String selectedColor = displayToColor.get(result.get());
                    int amount = calculateRent(selectedColor);



                    try { if(out!=null) out.writeUTF("ACTION:rent:" + amount); } catch(IOException e){}
                } else {
                    movesPlayed--;
                    createCard("Aksiyon", fileName, true);
                }
            }
        }
        // 2. PASS GO
        else if (lower.contains("passgo")) {
            drawCard();
            drawCard();
            showAlert("PASS GO", "You drew 2 cards!");
            try { if (out != null) out.writeUTF("ACTION:passgo"); } catch (IOException e) {}
        }
        // 3. SLY DEAL
        else if (lower.contains("slydeal")) {
            StackPane prop = selectOpponentProperty();
            if (prop != null) {
                String propFile = (String) prop.getUserData();
                pendingActionType = "slydeal";
                pendingActionData = propFile;
                showAlert("SLY DEAL", "Steal request sent... Waiting for opponent.");
                try { if (out != null) out.writeUTF("ACTION_REQUEST:slydeal:" + propFile); } catch (IOException e) {}
            }
        }
        // 4. DEAL BREAKER
        else if (lower.contains("dealbreaker")) {
            List<String> completeSets = new ArrayList<>();
            for (String color : oppPropertySets.keySet()) {
                if (oppPropertySets.get(color).getChildren().size() >= getFullSetSize(color)) {
                    completeSets.add(color);
                }
            }
            if (!completeSets.isEmpty()) {
                List<String> displayChoices = new ArrayList<>();
                Map<String, String> displayToColor = new HashMap<>();
                for (String color : completeSets) {
                    String displayName = getColorDisplayName(color);
                    displayChoices.add(displayName);
                    displayToColor.put(displayName, color);
                }

                javafx.scene.control.ChoiceDialog<String> dialog = new javafx.scene.control.ChoiceDialog<>(displayChoices.get(0), displayChoices);
                dialog.setTitle("Deal Breaker");
                dialog.setHeaderText("Which full set do you want to steal?");
                Optional<String> result = dialog.showAndWait();
                if (result.isPresent()) {
                    String color = displayToColor.get(result.get());
                    pendingActionType = "dealbreaker";
                    pendingActionData = color;
                    showAlert("DEAL BREAKER", "Set steal request sent... Waiting for opponent.");
                    try { if (out != null) out.writeUTF("ACTION_REQUEST:dealbreaker:" + color); } catch (IOException e) {}
                }
            } else {
                showAlert("DEAL BREAKER", "Opponent has no full sets!");
                movesPlayed--; createCard("Aksiyon", fileName, true);
            }
        }
        // 5. DEBT COLLECTOR
        else if (lower.contains("debtcollector")) {
            showAlert("DEBT COLLECTOR", "Demanded 5M from opponent!");
            try { if (out != null) out.writeUTF("ACTION:debt:5"); } catch (IOException e) {}
        }
        // 6. BIRTHDAY
        else if (lower.contains("birthday")) {
            showAlert("IT'S MY BIRTHDAY", "Demanded 2M from opponent!");
            try { if (out != null) out.writeUTF("ACTION:birthday:2"); } catch (IOException e) {}
        }
        // 7. HOUSE
        else if (lower.contains("house")) {
            javafx.scene.control.Alert choiceAlert = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.CONFIRMATION);
            choiceAlert.setTitle("HOUSE CARD");
            choiceAlert.setHeaderText("How do you want to use the House card?");
            javafx.scene.control.ButtonType btnSet = new javafx.scene.control.ButtonType("Add to Property Set");
            javafx.scene.control.ButtonType btnBank = new javafx.scene.control.ButtonType("Put in Bank (3M)");
            javafx.scene.control.ButtonType btnCancel = new javafx.scene.control.ButtonType("CANCEL", javafx.scene.control.ButtonBar.ButtonData.CANCEL_CLOSE);
            choiceAlert.getButtonTypes().setAll(btnSet, btnBank, btnCancel);
            Optional<javafx.scene.control.ButtonType> result = choiceAlert.showAndWait();

            if (result.isPresent() && result.get() == btnSet) {
                List<String> availableSets = new ArrayList<>();
                for (String color : myPropertySets.keySet()) {
                    StackPane setStack = myPropertySets.get(color);
                    if (setStack.getChildren().size() >= getFullSetSize(color) && !hasHouse(setStack)) {
                        availableSets.add(color);
                    }
                }
                if (availableSets.isEmpty()) {
                    showAlert("HOUSE", "No complete sets available to add a House!");
                    movesPlayed--; createCard("Aksiyon", fileName, true);
                } else {
                    List<String> displayChoices = new ArrayList<>();
                    Map<String, String> displayToColor = new HashMap<>();
                    for (String color : availableSets) {
                        String displayName = getColorDisplayName(color);
                        displayChoices.add(displayName);
                        displayToColor.put(displayName, color);
                    }
                    javafx.scene.control.ChoiceDialog<String> dialog = new javafx.scene.control.ChoiceDialog<>(displayChoices.get(0), displayChoices);
                    dialog.setTitle("House Card"); dialog.setHeaderText("Select a set:");
                    Optional<String> setChoice = dialog.showAndWait();
                    if (setChoice.isPresent()) {
                        String color = displayToColor.get(setChoice.get());
                        StackPane setStack = myPropertySets.get(color);
                        Image img = loadImg(fileName); ImageView view = new ImageView(img); view.setFitWidth(40); view.setFitHeight(40);
                        StackPane houseVisual = new StackPane(view); houseVisual.setUserData("HOUSE:" + fileName);
                        double offset = setStack.getChildren().size() * 25; houseVisual.setTranslateY(offset);
                        setStack.getChildren().add(houseVisual);
                        showAlert("HOUSE", "House added to " + setChoice.get() + " set!");
                        try { if (out != null) out.writeUTF("ACTION:house:" + color); } catch (IOException e) {}
                    }
                }
            } else if (result.isPresent() && result.get() == btnBank) {
                Image img = loadImg(fileName); ImageView view = new ImageView(img); view.setFitWidth(80); view.setFitHeight(120);
                StackPane visual = new StackPane(view); visual.setUserData(fileName); addBankHoverEffect(visual);
                double shift2 = myBankStack.getChildren().size() * 20; visual.setTranslateX(shift2);
                myBankStack.getChildren().add(visual);
                showAlert("BANK", "House added to bank as 3M!");
            } else { movesPlayed--; createCard("Aksiyon", fileName, true); }
        }
        // 8. HOTEL
        else if (lower.contains("hotel")) {
            javafx.scene.control.Alert choiceAlert = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.CONFIRMATION);
            choiceAlert.setTitle("HOTEL CARD"); choiceAlert.setHeaderText("How do you want to use the Hotel card?");
            javafx.scene.control.ButtonType btnSet = new javafx.scene.control.ButtonType("Add to Property Set");
            javafx.scene.control.ButtonType btnBank = new javafx.scene.control.ButtonType("Put in Bank (4M)");
            javafx.scene.control.ButtonType btnCancel = new javafx.scene.control.ButtonType("Cancel", javafx.scene.control.ButtonBar.ButtonData.CANCEL_CLOSE);
            choiceAlert.getButtonTypes().setAll(btnSet, btnBank, btnCancel);
            Optional<javafx.scene.control.ButtonType> result = choiceAlert.showAndWait();

            if (result.isPresent() && result.get() == btnSet) {
                List<String> setsWithHouse = new ArrayList<>();
                for (String color : myPropertySets.keySet()) {
                    StackPane setStack = myPropertySets.get(color);
                    if (setStack.getChildren().size() >= getFullSetSize(color) && hasHouse(setStack) && !hasHotel(setStack)) {
                        setsWithHouse.add(color);
                    }
                }
                if (setsWithHouse.isEmpty()) {
                    showAlert("HOTEL", "No eligible sets! You need a full set with a House.");
                    movesPlayed--; createCard("Aksiyon", fileName, true);
                } else {
                    List<String> displayChoices = new ArrayList<>(); Map<String, String> displayToColor = new HashMap<>();
                    for (String color : setsWithHouse) { String displayName = getColorDisplayName(color); displayChoices.add(displayName); displayToColor.put(displayName, color); }
                    javafx.scene.control.ChoiceDialog<String> dialog = new javafx.scene.control.ChoiceDialog<>(displayChoices.get(0), displayChoices);
                    dialog.setTitle("HOTEL CARD"); dialog.setHeaderText("Select a set:");
                    Optional<String> setChoice = dialog.showAndWait();
                    if (setChoice.isPresent()) {
                        String color = displayToColor.get(setChoice.get());
                        StackPane setStack = myPropertySets.get(color);
                        Image img = loadImg(fileName); ImageView view = new ImageView(img); view.setFitWidth(40); view.setFitHeight(40);
                        StackPane hotelVisual = new StackPane(view); hotelVisual.setUserData("HOTEL:" + fileName);
                        double offset = setStack.getChildren().size() * 25; hotelVisual.setTranslateY(offset);
                        setStack.getChildren().add(hotelVisual);
                        showAlert("HOTEL", "Hotel added to " + setChoice.get() + " set!");
                        try { if (out != null) out.writeUTF("ACTION:hotel:" + color); } catch (IOException e) {}
                    }
                }
            } else if (result.isPresent() && result.get() == btnBank) {
                Image img = loadImg(fileName); ImageView view = new ImageView(img); view.setFitWidth(80); view.setFitHeight(120);
                StackPane visual = new StackPane(view); visual.setUserData(fileName); addBankHoverEffect(visual);
                double shift2 = myBankStack.getChildren().size() * 20; visual.setTranslateX(shift2);
                myBankStack.getChildren().add(visual);
                showAlert( "BANK", "Hotel added to bank as 4M.");
            } else { movesPlayed--; createCard("Aksiyon", fileName, true); }
        }
        // 9. FORCE DEAL
        else if (lower.contains("forcedeal")) {
            List<StackPane> myProps = new ArrayList<>();
            for (StackPane setStack : myPropertySets.values()) {
                for (Node node : setStack.getChildren()) {
                    if (node instanceof StackPane) {
                        String userData = (String) node.getUserData();
                        if (userData != null && !userData.startsWith("HOUSE:") && !userData.startsWith("HOTEL:")) { myProps.add((StackPane) node); }
                    }
                }
            }
            if (myProps.isEmpty()) { showAlert("FORCE DEAL", "You have no properties to trade!"); movesPlayed--; createCard("Aksiyon", fileName, true); return; }

            List<StackPane> oppProps = new ArrayList<>();
            for (StackPane setStack : oppPropertySets.values()) {
                for (Node node : setStack.getChildren()) {
                    if (node instanceof StackPane) {
                        String userData = (String) node.getUserData();
                        if (userData != null && !userData.startsWith("HOUSE:") && !userData.startsWith("HOTEL:")) { oppProps.add((StackPane) node); }
                    }
                }
            }
            if (oppProps.isEmpty()) { showAlert("FORCE DEAL", "Opponent has no properties!"); movesPlayed--; createCard("Aksiyon", fileName, true); return; }

            // 1. Select My Property to Give
            List<String> myDisplayChoices = new ArrayList<>(); Map<String, String> myDisplayToFile = new HashMap<>();
            for (StackPane prop : myProps) { String f = (String) prop.getUserData(); String d = getPropertyDisplayName(f); myDisplayChoices.add(d); myDisplayToFile.put(d, f); }
            javafx.scene.control.ChoiceDialog<String> myDialog = new javafx.scene.control.ChoiceDialog<>(myDisplayChoices.get(0), myDisplayChoices);
            myDialog.setTitle("Force Deal - Give"); myDialog.setHeaderText("Select YOUR property to give:");
            Optional<String> myResult = myDialog.showAndWait();
            if (!myResult.isPresent()) { movesPlayed--; createCard("Aksiyon", fileName, true); return; }
            String myPropFile = myDisplayToFile.get(myResult.get());


            List<String> oppDisplayChoices = new ArrayList<>(); Map<String, String> oppDisplayToFile = new HashMap<>();
            for (StackPane prop : oppProps) { String f = (String) prop.getUserData(); String d = getPropertyDisplayName(f); oppDisplayChoices.add(d); oppDisplayToFile.put(d, f); }
            javafx.scene.control.ChoiceDialog<String> oppDialog = new javafx.scene.control.ChoiceDialog<>(oppDisplayChoices.get(0), oppDisplayChoices);
            oppDialog.setTitle("Force Deal - Take"); oppDialog.setHeaderText("Select OPPONENT'S property to take:");
            Optional<String> oppResult = oppDialog.showAndWait();
            if (!oppResult.isPresent()) { movesPlayed--; createCard("Aksiyon", fileName, true); return; }
            String oppPropFile = oppDisplayToFile.get(oppResult.get());

            pendingActionType = "forcedeal"; pendingActionData = myPropFile + ":" + oppPropFile;
            showAlert("FORCE DEAL", "Trade request sent...");
            try { if (out != null) out.writeUTF("ACTION_REQUEST:forcedeal:" + myPropFile + ":" + oppPropFile); } catch (IOException e) {}
        }

        // 11. JUST SAY NO
        else if (lower.contains("justsayno")) {
            showAlert("JUST SAY NO", "You can only play this card when the opponent plays an action against you!");
            movesPlayed--; createCard("Aksiyon", fileName, true);
        }

        else {
            showAlert("ACTION", "This action card is not yet supported.");
            movesPlayed--; createCard("Aksiyon", fileName, true);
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
            showAlert("ERROR", "Opponent has no properties!");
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
        dialog.setTitle("Select Property");
        dialog.setHeaderText("Which property do you want to steal?");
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
            int r = fromMe ? 1 : 3;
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
            double shift = bank.getChildren().size() * 35;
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
        alert.setHeaderText("Opponent played " + actionName + "!");
        alert.setContentText("Do you want to use a 'Just Say No' card to block it?");

        javafx.scene.control.ButtonType btnYes = new javafx.scene.control.ButtonType("Yes, Block it!");
        javafx.scene.control.ButtonType btnNo = new javafx.scene.control.ButtonType("No",
                javafx.scene.control.ButtonBar.ButtonData.CANCEL_CLOSE);

        alert.getButtonTypes().setAll(btnYes, btnNo);
        Optional<javafx.scene.control.ButtonType> result = alert.showAndWait();

        if (result.isPresent() && result.get() == btnYes) {
            useJustSayNo();
            showAlert("BLOCKED!", actionName + " has been blocked!");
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
                showAlert("SLY DEAL", "Opponent stole your property!");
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
                showAlert("DEAL BREAKER", "Opponent stole your " + color + " set!");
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

                oppPropToGain.setTranslateY(targetSet.getChildren().size() * 35);
                oppPropToGain.setTranslateX(0);
                targetSet.getChildren().add(oppPropToGain);
            }
            showAlert("FORCE DEAL", "Opponent swapped properties with you!");
            try {
                if (out != null) {
                    out.writeUTF("ACTION_ACCEPT:forcedeal:" + oppGives + ":" + oppTakes);
                }
            } catch (IOException e) {   handleConnectionError("Connection Error");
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
                    tableGrid.add(targetSet, c, 3);
                }
                prop.setTranslateY(targetSet.getChildren().size() * 25);
                prop.setTranslateX(0);
                targetSet.getChildren().add(prop);
            }
            showAlert("SLY DEAL", "Property stolen successfully!");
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
                            tableGrid.add(targetSet, c, 3);
                        }
                        cardPane.setTranslateY(targetSet.getChildren().size() * 25);
                        cardPane.setTranslateX(0);
                        targetSet.getChildren().add(cardPane);
                    }
                }
            }
            showAlert("DEAL BREAKER", color + " set stolen successfully!");
            pendingActionType = null;
            pendingActionData = null;
            checkWin();
        }
        // Force Deal accepted - execute the swap from our side
        else if (action.equals("forcedeal") && parts.length >= 4) {
            String myPropFile = parts[2];
            String oppPropFile = parts[3];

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

            showAlert("FORCE DEAL", "Properties swapped successfully!");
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
            showAlert("BLOCKED!", "Opponent used Just Say No!\n" + blockedAction + " was cancelled!");
            return;
        }

        // Pass Go - opponent drew 2 cards (non-blockable)
        if (action.equals("passgo")) {
            showAlert("OPPONENT", "Opponent played Pass Go (Drew 2 cards).");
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
                showAlert("SLY DEAL", "Opponent stole your property!");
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
                showAlert("DEAL BREAKER", "Opponent stole your " + color + " set!");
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


        else if (action.equals("rent") && parts.length >= 3) {
            if (offerJustSayNoBlock("RENT")) {
                return;
            }
            int amount = Integer.parseInt(parts[2]);
            startPaymentMode(amount, "RENT PAYMENT");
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
                        addBankHoverEffect(cardVisual);
                        double shift = myBankStack.getChildren().size() * 25;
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
            String message = "Opponent made a payment!";
            if (moneyReceived > 0)
                message += "\n" + moneyReceived + " money cards added to your bank.";
            if (propsReceived > 0)
                message += "\n" + propsReceived + " property cards added to your table.";
            showAlert("PAYMENT RECEIVED", message);
        }
        // House - opponent added house
        else if (action.equals("house") && parts.length >= 3) {
            String color = parts[2];
            showAlert("OPPONENT", "Opponent added a House to " + color + " set!");
        }
        // Hotel - opponent added hotel
        else if (action.equals("hotel") && parts.length >= 3) {
            String color = parts[2];
            showAlert("OPPONENT", "Opponent added a Hotel to " + color + " set!");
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
            showAlert("FORCE DEAL", "Opponent played Force Deal! Properties swapped.");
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
        isPaymentMode = true;
        paymentAmountNeeded = amount;
        paymentAmountSelected = 0;
        selectedPaymentCards.clear();

        // Make all cards clickable with green border
        makeCardsClickableForPayment();

        showAlert(reason, "Opponent requests " + amount + "M!\nClick your Bank/Property cards to pay (Green Border).");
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
        System.out.println("Se ilen: " + paymentAmountSelected + "M / " + paymentAmountNeeded + "M");

        // Check if enough
        if (paymentAmountSelected >= paymentAmountNeeded) {
            finishPayment();
        }
    }

    // Payment complete - send to opponent
    private void finishPayment() {

        StringBuilder cardList = new StringBuilder();
        for (StackPane card : selectedPaymentCards) {
            String fileName = (String) card.getUserData();
            cardList.append(fileName).append(",");

            Node parent = card.getParent();
            if (parent instanceof StackPane) {
                ((StackPane) parent).getChildren().remove(card);
            } else if (parent instanceof HBox) {
                ((HBox) parent).getChildren().remove(card);
            }
        }


        try {
            if (out != null) {
                out.writeUTF("ACTION:payment:" + cardList.toString());
            }
        } catch (IOException e) {
            handleConnectionError("Connection Error");
        }


        int paidAmount = paymentAmountSelected;


        endPaymentMode();


        showAlert("PAYMENT COMPLETE", paidAmount + "M paid successfully!");


    }

    private void endPaymentMode() {
        isPaymentMode = false;
        paymentAmountNeeded = 0;
        paymentAmountSelected = 0;
        selectedPaymentCards.clear();


        for (Node node : myBankStack.getChildren()) {
            if (node instanceof StackPane) {
                StackPane card = (StackPane) node;


                card.setStyle("");


                card.setMouseTransparent(false);


                card.setOnMouseClicked(null);


                addBankHoverEffect(card);
            }
        }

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


                    if (isDiscardMode) {
                        discardCardToTrash(card);
                        return;
                    }


                    if (!isMyTurn || isGameOver)
                        return;
                    if (movesPlayed >= MAX_MOVES) {
                        showAlert("NO MOVES LEFT", "Max 3 moves allowed!");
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
                    } catch (Exception ex) {  handleConnectionError("Connection Error");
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

        addBankHoverEffect(card);
        double shift = myBankStack.getChildren().size() * 35;
        card.setTranslateX(shift);
        card.setTranslateY(0);
        myBankStack.getChildren().add(card);
    }
    // Hata yönetimi için yeni metod
    private void handleConnectionError(String message) {
        Platform.runLater(() -> {
            Alert alert = new Alert(Alert.AlertType.ERROR);
            alert.setTitle("Connection Lost");
            alert.setHeaderText("Disconnected from Server");
            alert.setContentText(message + "\nPlease restart the game.");
            alert.showAndWait();
            System.exit(0);
        });
    }

    private void addBankHoverEffect(StackPane cardVisual) {

        cardVisual.setOnMouseEntered(e -> {
            if (!isPaymentMode && !isGameOver) {

                cardVisual.setViewOrder(-1000);

                javafx.animation.ScaleTransition st = new javafx.animation.ScaleTransition(javafx.util.Duration.millis(200), cardVisual);
                st.setToX(1.2);
                st.setToY(1.2);
                st.play();

                javafx.animation.TranslateTransition tt = new javafx.animation.TranslateTransition(javafx.util.Duration.millis(200), cardVisual);

                tt.setToY(-60);
                tt.play();


                cardVisual.setStyle("-fx-cursor: hand; -fx-effect: dropshadow(three-pass-box, rgba(0,0,0,0.8), 20, 0, 0, 10);");
            }
        });

        cardVisual.setOnMouseExited(e -> {
            if (!isPaymentMode && !isGameOver) {

                cardVisual.setViewOrder(0);


                javafx.animation.ScaleTransition st = new javafx.animation.ScaleTransition(javafx.util.Duration.millis(200), cardVisual);
                st.setToX(1.0);
                st.setToY(1.0);
                st.play();


                javafx.animation.TranslateTransition tt = new javafx.animation.TranslateTransition(javafx.util.Duration.millis(200), cardVisual);
                tt.setToY(0);
                tt.play();

                cardVisual.setStyle("");
            }
        });
    }
    private void discardCardToTrash(StackPane cardVisual) {

        playerHandBox.getChildren().remove(cardVisual);


        cardVisual.setOnMouseClicked(null);
        cardVisual.setOnMouseEntered(null);
        cardVisual.setOnMouseExited(null);
        cardVisual.setStyle("");
        cardVisual.setRotate(Math.random() * 20 - 10);


        cardVisual.setScaleX(0.8);
        cardVisual.setScaleY(0.8);
        discardPileStack.getChildren().add(cardVisual);

        try {
            String fileName = (String) cardVisual.getUserData();
            if (out != null) out.writeUTF("ACTION:discard:" + fileName);
        } catch (IOException e) { }


        if (playerHandBox.getChildren().size() <= MAX_HAND_SIZE) {
            isDiscardMode = false;
            playerHandBox.setStyle("");
            showAlert("DONE", "Hand limit reached. You can now press 'End Turn'.");
        }
    }
}
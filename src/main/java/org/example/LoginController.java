package org.example;

import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.stage.Stage;

public class LoginController {

    @FXML
    private TextField playerNameField;
    @FXML
    private Label errorLabel;

    // Store player name to pass to GameController
    public static String myPlayerName = "Oyuncu";

    @FXML
    private void onStartGame() {
        String name = playerNameField.getText().trim();

        if (name.isEmpty()) {
            errorLabel.setText("Lütfen ismini gir!");
            return;
        }

        if (name.length() < 2) {
            errorLabel.setText("İsim en az 2 karakter olmalı!");
            return;
        }

        // Store the name
        myPlayerName = name;

        // Load game screen
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/game.fxml"));
            Parent root = loader.load();

            Stage stage = (Stage) playerNameField.getScene().getWindow();
            stage.setScene(new Scene(root));
            stage.setTitle("Monopoly Deal - " + name);
        } catch (Exception e) {
            errorLabel.setText("Oyun yüklenemedi!");
            e.printStackTrace();
        }
    }
}

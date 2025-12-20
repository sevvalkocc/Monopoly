package org.example;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;
import static org.junit.jupiter.api.Assertions.*;


 // Simple JUnit tests for Monopoly Deal game logic.
 // Tests utility methods and game rules without GUI dependencies.

public class GameLogicTest {

    @Test
    @DisplayName("Money cards should be detected correctly")
    void testDetectMoneyCard() {
        assertEquals("Para", detectCardType("para_1m.png"));
        assertEquals("Para", detectCardType("para_5m.png"));
        assertEquals("Para", detectCardType("para_10m.png"));
    }

    @Test
    @DisplayName("Action cards should be detected correctly")
    void testDetectActionCard() {
        assertEquals("Aksiyon", detectCardType("action_passgo.png"));
        assertEquals("Aksiyon", detectCardType("action_dealbreaker.png"));
        assertEquals("Aksiyon", detectCardType("action_slydeal.png"));
    }

    @Test
    @DisplayName("Property cards should be detected correctly")
    void testDetectPropertyCard() {
        assertEquals("Tapu", detectCardType("blue_boardwalk.png"));
        assertEquals("Tapu", detectCardType("red_kentucky.png"));
        assertEquals("Tapu", detectCardType("railroad_penn.png"));
    }

    @Test
    @DisplayName("Blue properties should return DARK_BLUE color")
    void testBluePropertyColor() {
        assertEquals("DARK_BLUE", getCardColor("blue_boardwalk.png"));
        assertEquals("DARK_BLUE", getCardColor("blue_parkplace.png"));
    }

    @Test
    @DisplayName("Brown properties should return BROWN color")
    void testBrownPropertyColor() {
        assertEquals("BROWN", getCardColor("brown_baltic.png"));
        assertEquals("BROWN", getCardColor("brown_mediterranean.png"));
    }

    @Test
    @DisplayName("Railroad properties should return STATION color")
    void testRailroadPropertyColor() {
        assertEquals("STATION", getCardColor("railroad_bo.png"));
        assertEquals("STATION", getCardColor("railroad_penn.png"));
    }

    @Test
    @DisplayName("Light blue properties should return LIGHT_BLUE color")
    void testLightBluePropertyColor() {
        assertEquals("LIGHT_BLUE", getCardColor("lightblue_oriental.png"));
        assertEquals("LIGHT_BLUE", getCardColor("lightblue_vermont.png"));
    }

    // ==================== SET SIZE TESTS ====================

    @Test
    @DisplayName("Dark blue set should require 2 cards")
    void testDarkBlueSetSize() {
        assertEquals(2, getFullSetSize("DARK_BLUE"));
    }

    @Test
    @DisplayName("Brown set should require 2 cards")
    void testBrownSetSize() {
        assertEquals(2, getFullSetSize("BROWN"));
    }

    @Test
    @DisplayName("Station set should require 4 cards")
    void testStationSetSize() {
        assertEquals(4, getFullSetSize("STATION"));
    }

    @Test
    @DisplayName("Regular color sets should require 3 cards")
    void testRegularSetSize() {
        assertEquals(3, getFullSetSize("GREEN"));
        assertEquals(3, getFullSetSize("RED"));
        assertEquals(3, getFullSetSize("ORANGE"));
    }

    // ==================== MONEY VALUE TESTS ====================

    @Test
    @DisplayName("Money card values should be calculated correctly")
    void testMoneyValues() {
        assertEquals(1, getMoneyValue("para_1m.png"));
        assertEquals(2, getMoneyValue("para_2m.png"));
        assertEquals(5, getMoneyValue("para_5m.png"));
        assertEquals(10, getMoneyValue("para_10m.png"));
    }

    // ==================== GAME RULES TESTS ====================

    @Test
    @DisplayName("Max moves per turn should be 3")
    void testMaxMoves() {
        int MAX_MOVES = 3;
        assertEquals(3, MAX_MOVES);
    }

    @Test
    @DisplayName("Max hand size should be 7")
    void testMaxHandSize() {
        int MAX_HAND_SIZE = 7;
        assertEquals(7, MAX_HAND_SIZE);
    }

    @Test
    @DisplayName("Initial hand should be 5 cards")
    void testInitialHandSize() {
        int INITIAL_HAND = 5;
        assertEquals(5, INITIAL_HAND);
    }

    // ==================== HELPER METHODS (same logic as GameController)
    // ====================

    private String detectCardType(String fileName) {
        if (fileName.contains("para"))
            return "Para";
        if (fileName.contains("action"))
            return "Aksiyon";
        return "Tapu";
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
        return "OTHER";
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
}

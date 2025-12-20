package org.example.view;

import javafx.scene.layout.Pane;
import javafx.scene.Node;

public class TableViewHelper {

    private final Pane tablePane;

    public TableViewHelper(Pane tablePane) {
        this.tablePane = tablePane;
    }

    public void addCardToTable(Node cardNode, double x, double y) {
        cardNode.setTranslateX(x);
        cardNode.setTranslateY(y);
        tablePane.getChildren().add(cardNode);
    }

    public void removeCard(Node cardNode) {
        tablePane.getChildren().remove(cardNode);
    }
}

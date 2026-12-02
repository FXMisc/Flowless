package org.fxmisc.flowless;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.scene.Scene;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import org.junit.Test;
import org.reactfx.Subscription;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * A cell whose layout is dirty but whose size did not change (for example a restyled line in a text editor)
 * keeps its memoized size, so the size estimates are not invalidated on every layout pass.
 */
public class UnchangedCellSizeTest extends FlowlessTestBase {

    private ObservableList<Double> items;
    private VirtualFlow<Double, Cell<Double, Region>> flow;

    @Override
    public void start(Stage stage) {
        items = FXCollections.observableArrayList();
        for (int i = 0; i < 100; ++i) {
            items.add(16.0);
        }
        flow = VirtualFlow.createVertical(items, height -> {
            Region reg = new Region();
            reg.setPrefHeight(height);
            return Cell.wrapNode(reg);
        });
        // 25 cells (each 16px high) fit into the viewport
        stage.setScene(new Scene(new StackPane(flow), 200, 400));
        stage.show();
    }

    private int countInvalidationsWhile(Runnable action) {
        int[] count = {0};
        Subscription sub = flow.totalHeightEstimateProperty().observeInvalidations(old -> count[0]++);
        interact(() -> {
            action.run();
            flow.layout();
        });
        interact(sub::unsubscribe);
        return count[0];
    }

    @Test
    public void relayout_of_cells_with_unchanged_size_keeps_the_height_estimate() {
        double before = flow.totalHeightEstimateProperty().getValue();
        int invalidations = countInvalidationsWhile(
                () -> flow.visibleCells().forEach(cell -> cell.getNode().requestLayout()));
        assertEquals(0, invalidations);
        assertEquals(before, flow.totalHeightEstimateProperty().getValue(), 0.0);
    }

    @Test
    public void relayout_of_a_cell_whose_size_changed_updates_the_height_estimate() {
        double before = flow.totalHeightEstimateProperty().getValue();
        int invalidations = countInvalidationsWhile(() -> {
            Region node = flow.visibleCells().get(3).getNode();
            node.setPrefHeight(48.0);
            node.requestLayout();
        });
        assertTrue(invalidations > 0);
        assertTrue(flow.totalHeightEstimateProperty().getValue() > before);
    }
}

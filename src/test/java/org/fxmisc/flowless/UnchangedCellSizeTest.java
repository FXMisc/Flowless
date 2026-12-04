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

    private double heightEstimate() {
        double[] estimate = {0};
        interact(() -> estimate[0] = flow.totalHeightEstimateProperty().getValue());
        return estimate[0];
    }

    private int countInvalidationsWhile(Runnable action) {
        int[] count = {0};
        Subscription[] sub = {null};
        interact(() -> sub[0] = flow.totalHeightEstimateProperty().observeInvalidations(old -> count[0]++));
        interact(() -> {
            action.run();
            flow.layout();
        });
        interact(() -> sub[0].unsubscribe());
        return count[0];
    }

    @Test
    public void relayout_of_cells_with_unchanged_size_keeps_the_height_estimate() {
        double before = heightEstimate();
        int invalidations = countInvalidationsWhile(
                () -> flow.visibleCells().forEach(cell -> cell.getNode().requestLayout()));
        assertEquals(0, invalidations);
        assertEquals(before, heightEstimate(), 0.0);
    }

    @Test
    public void relayout_of_a_cell_whose_size_changed_updates_the_height_estimate() {
        double before = heightEstimate();
        int invalidations = countInvalidationsWhile(() -> {
            Region node = flow.visibleCells().get(3).getNode();
            node.setPrefHeight(48.0);
            node.requestLayout();
        });
        assertTrue(invalidations > 0);
        assertTrue(heightEstimate() > before);
    }
}

package org.fxmisc.flowless;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.scene.Scene;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;

/**
 * Tests that {@link VirtualFlow#refreshCells(int, int)} picks up a cell's new size, keeps the viewport where it
 * is, and accepts any range.
 */
public class RefreshCellsTest extends FlowlessTestBase {

    private static final double CELL_HEIGHT = 16.0;

    /** The height each item's cell gets when it is created; changing it does not change the items. */
    private final double[] heights = new double[200];

    private ObservableList<Integer> items;
    private VirtualFlow<Integer, Cell<Integer, Region>> flow;

    @Override
    public void start(Stage stage) {
        Arrays.fill(heights, CELL_HEIGHT);

        items = FXCollections.observableArrayList();
        for (int i = 0; i < heights.length; ++i) {
            items.add(i);
        }

        flow = VirtualFlow.createVertical(items, i -> {
            Region region = new Region();
            region.setPrefHeight(heights[i]);
            return Cell.wrapNode(region);
        });

        // 25 cells (each 16px high) fit into the viewport
        stage.setScene(new Scene(new StackPane(flow), 200, 400));
        stage.show();
    }

    private Region visibleNode(int itemIndex) {
        return flow.getCellIfVisible(itemIndex)
                .orElseThrow(() -> new AssertionError("item " + itemIndex + " is not visible"))
                .getNode();
    }

    @Test
    public void refreshed_cell_is_laid_out_at_its_new_size() {
        interact(() -> flow.showAtOffset(100, 7.0));

        heights[100] = 2 * CELL_HEIGHT;
        interact(() -> flow.refreshCells(100, 101));

        interact(() -> {
            assertEquals(7.0, visibleNode(100).getLayoutY(), 0.0);
            assertEquals(2 * CELL_HEIGHT, visibleNode(100).getHeight(), 0.0);
            // the cells after it move down
            assertEquals(7.0 + 2 * CELL_HEIGHT, visibleNode(101).getLayoutY(), 0.0);
        });
    }

    @Test
    public void refreshed_cell_can_shrink() {
        interact(() -> flow.showAsFirst(0));

        heights[5] = CELL_HEIGHT / 2;
        interact(() -> flow.refreshCells(5, 6));

        interact(() -> {
            assertEquals(CELL_HEIGHT / 2, visibleNode(5).getHeight(), 0.0);
            assertEquals(5 * CELL_HEIGHT + CELL_HEIGHT / 2, visibleNode(6).getLayoutY(), 0.0);
        });
    }

    @Test
    public void refreshed_cell_outside_viewport_has_its_new_size_when_scrolled_into_view() {
        // display item 150 once, so its size is memoized, then scroll away from it
        interact(() -> flow.showAsFirst(150));
        interact(() -> flow.showAsFirst(0));

        heights[150] = 2 * CELL_HEIGHT;
        interact(() -> flow.refreshCells(150, 151));
        interact(() -> flow.showAsFirst(150));

        interact(() -> {
            assertEquals(2 * CELL_HEIGHT, visibleNode(150).getHeight(), 0.0);
            assertEquals(2 * CELL_HEIGHT, visibleNode(151).getLayoutY(), 0.0);
        });
    }

    @Test
    public void refreshing_unchanged_cells_does_not_move_the_viewport() {
        interact(() -> flow.showAtOffset(100, 7.0));
        double[] before = new double[25];
        interact(() -> {
            for (int i = 0; i < before.length; ++i) {
                before[i] = visibleNode(99 + i).getLayoutY();
            }
        });

        interact(() -> flow.refreshCells(0, items.size()));

        interact(() -> {
            for (int i = 0; i < before.length; ++i) {
                assertEquals("item " + (99 + i), before[i], visibleNode(99 + i).getLayoutY(), 0.0);
            }
        });
    }

    @Test
    public void refreshing_cells_of_an_empty_list_does_nothing() {
        interact(() -> items.clear());
        interact(() -> flow.refreshCells(0, items.size()));
        interact(() -> flow.refreshCells(0, 10));
        interact(() -> assertEquals(0, flow.visibleCells().size()));
    }
}

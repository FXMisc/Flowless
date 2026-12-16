package org.fxmisc.flowless;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.scene.layout.Region;

/**
 * Tests that {@link VirtualFlow#hit(double, double)} copes with items that changed since the flow's last layout
 * when {@link VirtualFlow#layout()} cannot bring the flow up to date first: when the hit comes while the flow is
 * being laid out, here from the layout of a cell, after the items changed.
 */
public class HitTest extends FlowlessTestBase {

    private static final double CELL_HEIGHT = 20.0;

    private ObservableList<Integer> items;
    private VirtualFlow<Integer, Cell<Integer, Region>> flow;

    /** Run once, from the next {@link LayoutHookRegion#layoutChildren()} of any cell. */
    private Runnable onCellLayout;

    private class LayoutHookRegion extends Region {
        LayoutHookRegion() {
            setPrefHeight(CELL_HEIGHT);
        }
        @Override
        protected void layoutChildren() {
            super.layoutChildren();
            Runnable hook = onCellLayout;
            if (hook != null) {
                onCellLayout = null;
                hook.run();
            }
        }
    }

    /** Creates a flow of 100 items showing items 50 to 59 (10 cells fit). */
    private void createFlow() {
        items = FXCollections.observableArrayList();
        for (int i = 0; i < 100; ++i) {
            items.add(i);
        }
        flow = VirtualFlow.createVertical(items, i -> {
            Cell<Integer, Region> cell = Cell.wrapNode(new LayoutHookRegion());
            cell.getNode().setUserData(i);
            return cell;
        });
        flow.resize(100, 10 * CELL_HEIGHT);
        flow.layout();
        flow.showAsFirst(50);
        flow.layout();
        assertEquals(50, flow.getFirstVisibleIndex());
        assertEquals(59, flow.getLastVisibleIndex());
    }

    /**
     * Applies {@code change} to the items and then hits each of the 10 rows, from the layout of the last
     * displayed cell, which comes after the flow positioned its cells. (Being the flow's last child, removing
     * cells from there does not upset JavaFX's layout of the flow's children.)
     *
     * @return the hits, top row first
     */
    private List<VirtualFlowHit<Cell<Integer, Region>>> changeItemsAndHitDuringLayout(Runnable change) {
        List<VirtualFlowHit<Cell<Integer, Region>>> hits = new ArrayList<>();
        onCellLayout = () -> {
            change.run();
            for (int row = 0; row < 10; ++row) {
                hits.add(flow.hit(10, row * CELL_HEIGHT + CELL_HEIGHT / 2));
            }
        };
        flow.getCellIfVisible(59).get().getNode().requestLayout();
        flow.layout();
        assertEquals("the cell should have been laid out", 10, hits.size());
        return hits;
    }

    /** Asserts that the hit is on a cell, and that the cell displays the item at the hit's index. */
    private void assertHitsItsItem(VirtualFlowHit<Cell<Integer, Region>> hit) {
        assertTrue("hit should be on a cell", hit.isCellHit());
        assertEquals(items.get(hit.getCellIndex()), hit.getCell().getNode().getUserData());
    }

    @Test
    public void hit_after_the_displayed_items_were_removed() {
        // used to throw NoSuchElementException: the remembered first visible index (50) is still
        // within the items, but no cell is displayed for it anymore
        createFlow();
        changeItemsAndHitDuringLayout(() -> items.remove(45, 70))
                .forEach(this::assertHitsItsItem);
    }

    @Test
    public void hit_after_items_were_removed_up_to_the_displayed_ones() {
        // used to throw IndexOutOfBoundsException: the remembered first visible index (50) is beyond the items
        createFlow();
        changeItemsAndHitDuringLayout(() -> items.remove(0, 60))
                .forEach(this::assertHitsItsItem);
    }

    @Test
    public void hit_after_all_items_were_replaced_by_fewer() {
        createFlow();
        List<VirtualFlowHit<Cell<Integer, Region>>> hits =
                changeItemsAndHitDuringLayout(() -> items.setAll(Arrays.asList(1000, 1001, 1002)));

        assertHitsItsItem(hits.get(0));
        for (VirtualFlowHit<Cell<Integer, Region>> hit : hits) {
            assertTrue("hit should be on a cell or after the cells", hit.isCellHit() || hit.isAfterCells());
            if (hit.isCellHit()) {
                assertHitsItsItem(hit);
            }
        }
    }

    @Test
    public void hit_after_items_were_inserted_among_the_displayed_ones() {
        // used to throw NoSuchElementException: the inserted items have no cell until the next layout
        createFlow();
        changeItemsAndHitDuringLayout(() -> items.addAll(53, Arrays.asList(-1, -2, -3)))
                .forEach(this::assertHitsItsItem);
    }

    @Test
    public void hit_after_a_displayed_item_was_replaced() {
        // used to throw NoSuchElementException: the new item has no cell until the next layout
        createFlow();
        changeItemsAndHitDuringLayout(() -> items.set(55, -1))
                .forEach(this::assertHitsItsItem);
    }

    @Test
    public void hit_after_layout_once_the_items_changed_during_layout() {
        createFlow();
        changeItemsAndHitDuringLayout(() -> items.remove(45, 70));

        flow.layout();
        VirtualFlowHit<Cell<Integer, Region>> hit = flow.hit(10, CELL_HEIGHT / 2);
        assertHitsItsItem(hit);
        assertEquals(flow.getFirstVisibleIndex(), hit.getCellIndex());
    }
}

package org.fxmisc.flowless;

import java.util.Optional;
import java.util.function.Function;
import java.util.NoSuchElementException;

import javafx.beans.value.ObservableObjectValue;
import javafx.geometry.Bounds;
import javafx.scene.control.IndexRange;

import org.reactfx.Subscription;
import org.reactfx.collection.LiveList;
import org.reactfx.collection.MemoizationList;
import org.reactfx.value.Val;
import org.reactfx.value.ValBase;

/**
 * Estimates the size of the entire viewport (if it was actually completely rendered) based on the known sizes of the
 * {@link Cell}s whose nodes are currently displayed in the viewport and an estimated average of
 * {@link Cell}s whose nodes are not displayed in the viewport. The meaning of {@link #breadthForCells} and
 * {@link #totalLengthEstimate} are dependent upon which implementation of {@link OrientationHelper} is used.
 */
final class SizeTracker {
    private final OrientationHelper orientation;
    private final ObservableObjectValue<Bounds> viewportBounds;
    private final MemoizationList<? extends Cell<?, ?>> cells;

    private final MemoizationList<Double> breadths;
    private final Val<Double> maxKnownMinBreadth;

    /** Stores either the greatest minimum cell's node's breadth or the viewport's breadth */
    private final Val<Double> breadthForCells;

    private final MemoizationList<Double> lengths;

    /** The function {@link #lengths} maps each cell with: its preferred length at the current breadth. */
    private final Val<Function<Cell<?, ?>, Double>> lengthFn;

    /** Stores either null or the average length of the cells' nodes currently displayed in the viewport */
    private final Val<Double> averageLengthEstimate;

    private final Val<Double> totalLengthEstimate;
    private final Val<Double> lengthOffsetEstimate;

    private final Subscription subscription;

    /**
     * Constructs a SizeTracker
     *
     * @param orientation if vertical, breadth = width and length = height;
     *                    if horizontal, breadth = height and length = width
     */
    public SizeTracker(
            OrientationHelper orientation,
            ObservableObjectValue<Bounds> viewportBounds,
            MemoizationList<? extends Cell<?, ?>> lazyCells) {
        this.orientation = orientation;
        this.viewportBounds = viewportBounds;
        this.cells = lazyCells;
        this.breadths = lazyCells.map(orientation::minBreadth).memoize();
        this.maxKnownMinBreadth = breadths.memoizedItems()
                .reduce(Math::max)
                .orElseConst(0.0);

        this.breadthForCells = Val.combine(
                maxKnownMinBreadth,
                viewportBounds,
                (a, b) -> Math.max(a, orientation.breadth(b)));

        this.lengthFn = (orientation instanceof HorizontalHelper ? breadthForCells : avoidFalseInvalidations(breadthForCells))
                .map(breadth -> cell -> orientation.prefLength(cell, breadth));

        this.lengths = cells.mapDynamic(lengthFn).memoize();
        LiveList<Double> knownLengths = this.lengths.memoizedItems();

        Val<Double> sumOfKnownLengths = knownLengths.reduce((a, b) -> a + b).orElseConst(0.0);
        Val<Integer> knownLengthCount = knownLengths.sizeProperty();

        this.averageLengthEstimate = Val.create(
                () -> {
                    // make sure to use pref lengths of all present cells
                    for(int i = 0; i < cells.getMemoizedCount(); ++i) try {
                        int j = cells.indexOfMemoizedItem(i);
                        lengths.force(j, j + 1);
                    }
                    catch ( IndexOutOfBoundsException IX ) {}
                    catch ( NoSuchElementException EX ) {}

                    int count = knownLengthCount.getValue();
                    return count == 0
                            ? null
                            : sumOfKnownLengths.getValue() / count;
                },
                sumOfKnownLengths, knownLengthCount);

        this.totalLengthEstimate = Val.combine(
                averageLengthEstimate, cells.sizeProperty(),
                (avg, n) -> n * avg);

        Val<Integer> firstVisibleIndex = Val.create(
                () -> cells.getMemoizedCount() == 0 ? null : cells.indexOfMemoizedItem(0),
                cells, cells.memoizedItems()); // need to observe cells.memoizedItems()
                // as well, because they may change without a change in cells.

        Val<Integer> knownLengthCountBeforeFirstVisibleCell = Val.create(() -> {
            return firstVisibleIndex.getOpt()
                    .map(i -> lengths.getMemoizedCountBefore(Math.min(i, lengths.size())))
                    .orElse(0);
        }, lengths, firstVisibleIndex);

        Val<Double> totalKnownLengthBeforeFirstVisibleCell = knownLengths.reduceRange(
                knownLengthCountBeforeFirstVisibleCell.map(n -> new IndexRange(0, n)),
                (a, b) -> a + b).orElseConst(0.0);

        Val<Double> unknownLengthEstimateBeforeFirstVisibleCell = Val.combine(
                firstVisibleIndex.orElseConst(0),
                knownLengthCountBeforeFirstVisibleCell,
                averageLengthEstimate,
                (firstIdx, knownCnt, avgLen) -> (firstIdx - knownCnt) * avgLen);

        Val<Double> firstCellMinY = cells.memoizedItems()
                .collapse(visCells -> visCells.isEmpty() ? null : visCells.get(0))
                .flatMap(orientation::minYProperty);

        lengthOffsetEstimate = Val.combine(
                totalKnownLengthBeforeFirstVisibleCell,
                unknownLengthEstimateBeforeFirstVisibleCell,
                firstCellMinY,
                (a, b, minY) -> Double.valueOf(Math.round(a + b - minY))
        )
        .orElseConst(0.0);

        // pinning totalLengthEstimate and lengthOffsetEstimate
        // binds it all together and enables memoization
        this.subscription = Subscription.multi(
                totalLengthEstimate.pin(),
                lengthOffsetEstimate.pin());
    }

    private static <T> Val<T> avoidFalseInvalidations(Val<T> src) {
        return new ValBase<T>() {
            @Override
            protected Subscription connect() {
                return src.observeChanges((obs, oldVal, newVal) -> invalidate());
            }

            @Override
            protected T computeValue() {
                return src.getValue();
            }
        };
    }

    public void dispose() {
        subscription.unsubscribe();
    }

    public Val<Double> maxCellBreadthProperty() {
        return maxKnownMinBreadth;
    }

    public double getViewportBreadth() {
        return orientation.breadth(viewportBounds.get());
    }

    public double getViewportLength() {
        return orientation.length(viewportBounds.get());
    }

    public Val<Double> averageLengthEstimateProperty() {
        return averageLengthEstimate;
    }

    public Optional<Double> getAverageLengthEstimate() {
        return averageLengthEstimate.getOpt();
    }

    public Val<Double> totalLengthEstimateProperty() {
        return totalLengthEstimate;
    }

    public Val<Double> lengthOffsetEstimateProperty() {
        return lengthOffsetEstimate;
    }

    public double breadthFor(int itemIndex) {
        assert cells.isMemoized(itemIndex);
        breadths.force(itemIndex, itemIndex + 1);
        return breadthForCells.getValue();
    }

    /** Drops the memoized size of the cell at {@code itemIndex}, so the next layout measures it again. */
    public void forgetSizeOf(int itemIndex) {
        forgetSizesOf(itemIndex, itemIndex + 1);
    }

    /**
     * Drops the memoized sizes of the cells from {@code fromItem} (inclusive) to {@code toItem} (exclusive), so
     * they are measured again the next time they are needed. The range is clamped to the items' bounds.
     */
    public void forgetSizesOf(int fromItem, int toItem) {
        fromItem = Math.max(fromItem, 0);
        toItem = Math.min(toItem, cells.size());
        if (fromItem < toItem) {
            breadths.forget(fromItem, toItem);
            lengths.forget(fromItem, toItem);
        }
    }

    /**
     * Like {@link #forgetSizeOf(int)}, but keeps the memoized size of the cell at {@code itemIndex} when it did
     * not change.
     *
     * <p>If the cell already has memoized sizes, it is measured again here and the memoized sizes are kept when
     * neither its minimum breadth nor its length changed. A cell whose layout is dirty often keeps its size (for
     * example a restyled line of text), and forgetting its size results in the size estimates of the whole
     * flow being recalculated.
     *
     * <p>Note that a cell whose size did change is measured twice, here and again by the next layout.
     * This is currently deemed acceptable because it only happens when a displayed cell changes size
     * in place (such as a font change), and then only a viewport's worth of cells are ever measured.
     */
    public void forgetSizeIfChanged(int itemIndex) {
        if (!sizeUnchanged(itemIndex)) {
            forgetSizeOf(itemIndex);
        }
    }

    /** True when the cell at {@code itemIndex} has memoized sizes and measuring it again gives the same ones. */
    private boolean sizeUnchanged(int itemIndex) {
        if (!cells.isMemoized(itemIndex) || !breadths.isMemoized(itemIndex) || !lengths.isMemoized(itemIndex)) {
            return false;
        }
        Cell<?, ?> cell = cells.get(itemIndex);
        // A changed minimum breadth can change the breadth every cell is laid out at, and with it every length.
        if (Double.compare(breadths.get(itemIndex), orientation.minBreadth(cell)) != 0) {
            return false;
        }
        return Double.compare(lengths.get(itemIndex), lengthFn.getValue().apply(cell)) == 0;
    }

    public double lengthFor(int itemIndex) {
        return lengths.get(itemIndex);
    }

    public double getCellLayoutBreadth() {
        return breadthForCells.getValue();
    }
}

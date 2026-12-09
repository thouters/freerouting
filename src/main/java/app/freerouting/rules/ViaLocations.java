package app.freerouting.rules;

import app.freerouting.geometry.planar.IntBox;
import app.freerouting.geometry.planar.IntPoint;
import app.freerouting.geometry.planar.Point;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A fixed set of via locations ({@code router.via_locations}). When a board has one, the autorouter
 * places vias only at these points, for example on the pre-drilled holes of a PCB blank with a
 * fixed via grid, and a via on such a point is not moved afterwards (shove fixed). The points are
 * in board coordinates; a location matches within {@link #tolerance()}. A location may name the via
 * padstacks it takes; then only vias of those padstacks may go there (e.g. a smaller via on the
 * landing of a connector pin). A location without names takes every via.
 */
public final class ViaLocations implements Serializable {

  private static final long serialVersionUID = 1L;

  /** Bucket edge of the spatial hash, in board units. */
  private final int cellSize;

  private final int tolerance;
  private final Map<Long, List<IntPoint>> cells = new HashMap<>();
  private final List<IntPoint> points = new ArrayList<>();

  /** Per location the via padstack names it takes; absent: every via. */
  private final Map<IntPoint, Set<String>> padstackNames = new HashMap<>();

  /**
   * Creates the set from points in board coordinates.
   *
   * @param points the allowed via centres
   * @param tolerance the distance in board units within which a location counts as on a point
   * @param cellSize the edge of a hash cell in board units, around the typical grid pitch
   */
  public ViaLocations(List<IntPoint> points, int tolerance, int cellSize) {
    this(points, Collections.emptyMap(), tolerance, cellSize);
  }

  /**
   * Creates the set from points in board coordinates, some restricted to named via padstacks.
   *
   * @param points the allowed via centres
   * @param padstackNames per point the via padstack names it takes; a point not in the map takes
   *     every via
   * @param tolerance the distance in board units within which a location counts as on a point
   * @param cellSize the edge of a hash cell in board units, around the typical grid pitch
   */
  public ViaLocations(
      List<IntPoint> points,
      Map<IntPoint, Set<String>> padstackNames,
      int tolerance,
      int cellSize) {
    this.tolerance = Math.max(0, tolerance);
    this.cellSize = Math.max(1, cellSize);
    Set<IntPoint> seen = new HashSet<>();
    for (IntPoint p : points) {
      if (!seen.add(p)) {
        continue;
      }
      this.points.add(p);
      this.cells.computeIfAbsent(key(cellOf(p.x), cellOf(p.y)), k -> new ArrayList<>()).add(p);
    }
    padstackNames.forEach((p, names) -> this.padstackNames.put(p, new HashSet<>(names)));
  }

  private int cellOf(int coordinate) {
    return Math.floorDiv(coordinate, this.cellSize);
  }

  private static long key(int cx, int cy) {
    return ((long) cx << 32) ^ (cy & 0xffffffffL);
  }

  /** The number of allowed locations. */
  public int size() {
    return this.points.size();
  }

  /** The matching tolerance in board units. */
  public int tolerance() {
    return this.tolerance;
  }

  /** All allowed locations. */
  public List<IntPoint> all() {
    return Collections.unmodifiableList(this.points);
  }

  /** The allowed location within the tolerance of {@code location}, or null. */
  public IntPoint nearest(Point location) {
    if (location == null) {
      return null;
    }
    double x = location.toFloat().x;
    double y = location.toFloat().y;
    int cx0 = cellOf((int) Math.floor(x - this.tolerance));
    int cx1 = cellOf((int) Math.ceil(x + this.tolerance));
    int cy0 = cellOf((int) Math.floor(y - this.tolerance));
    int cy1 = cellOf((int) Math.ceil(y + this.tolerance));
    IntPoint best = null;
    double bestDist = (double) this.tolerance * this.tolerance;
    for (int cx = cx0; cx <= cx1; cx++) {
      for (int cy = cy0; cy <= cy1; cy++) {
        List<IntPoint> cell = this.cells.get(key(cx, cy));
        if (cell == null) {
          continue;
        }
        for (IntPoint p : cell) {
          double dx = p.x - x;
          double dy = p.y - y;
          double d = dx * dx + dy * dy;
          if (d <= bestDist) {
            bestDist = d;
            best = p;
          }
        }
      }
    }
    return best;
  }

  /** Whether a via of some padstack may have its centre at {@code location}. */
  public boolean allows(Point location) {
    return nearest(location) != null;
  }

  /**
   * Whether a via of the padstack {@code padstackName} may have its centre at {@code location}: on
   * an allowed location that names no padstacks or names this one.
   */
  public boolean allows(Point location, String padstackName) {
    IntPoint p = nearest(location);
    if (p == null) {
      return false;
    }
    Set<String> names = this.padstackNames.get(p);
    return names == null || names.contains(padstackName);
  }

  /** The via padstack names the location {@code p} takes, or null if it takes every via. */
  public Set<String> padstackNames(IntPoint p) {
    Set<String> names = this.padstackNames.get(p);
    return names == null ? null : Collections.unmodifiableSet(names);
  }

  /**
   * The allowed locations inside {@code box}, half-open ({@code ll <= p < ur}), so that a point on
   * the border of two adjacent boxes belongs to exactly one of them.
   */
  public List<IntPoint> inBox(IntBox box) {
    List<IntPoint> result = new ArrayList<>();
    for (int cx = cellOf(box.ll.x); cx <= cellOf(box.ur.x); cx++) {
      for (int cy = cellOf(box.ll.y); cy <= cellOf(box.ur.y); cy++) {
        List<IntPoint> cell = this.cells.get(key(cx, cy));
        if (cell == null) {
          continue;
        }
        for (IntPoint p : cell) {
          if (p.x >= box.ll.x && p.x < box.ur.x && p.y >= box.ll.y && p.y < box.ur.y) {
            result.add(p);
          }
        }
      }
    }
    return result;
  }
}

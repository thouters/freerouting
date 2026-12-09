package app.freerouting.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.freerouting.geometry.planar.IntBox;
import app.freerouting.geometry.planar.IntPoint;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ViaLocationsTest {

  private final ViaLocations locations =
      new ViaLocations(
          List.of(new IntPoint(0, 0), new IntPoint(1000, 0), new IntPoint(-2540, 2540)), 5, 1000);

  @Test
  void allowsOnlyListedLocationsWithinTolerance() {
    assertTrue(locations.allows(new IntPoint(1000, 0)));
    assertTrue(locations.allows(new IntPoint(1003, -4)));
    assertTrue(locations.allows(new IntPoint(-2536, 2541)));
    assertFalse(locations.allows(new IntPoint(1006, 0)));
    assertFalse(locations.allows(new IntPoint(500, 0)));
    assertNull(locations.nearest(null));
    assertEquals(new IntPoint(-2540, 2540), locations.nearest(new IntPoint(-2539, 2541)));
  }

  @Test
  void boxesAreHalfOpenSoABorderPointBelongsToOneBox() {
    IntBox left = new IntBox(-3000, -100, 1000, 3000);
    IntBox right = new IntBox(1000, -100, 2000, 3000);
    List<IntPoint> inLeft = locations.inBox(left);
    assertEquals(2, inLeft.size());
    assertFalse(inLeft.contains(new IntPoint(1000, 0)));
    assertEquals(List.of(new IntPoint(1000, 0)), locations.inBox(right));
  }

  @Test
  void namedLocationsTakeOnlyTheirPadstacks() {
    IntPoint a = new IntPoint(0, 0);
    IntPoint b = new IntPoint(1000, 0);
    ViaLocations named = new ViaLocations(List.of(a, b, a), Map.of(b, Set.of("SMALL")), 5, 1000);
    assertEquals(2, named.size());
    assertTrue(named.allows(a, "VIA"));
    assertTrue(named.allows(a, "SMALL"));
    assertTrue(named.allows(new IntPoint(1002, 1), "SMALL"));
    assertFalse(named.allows(b, "VIA"));
    assertTrue(named.allows(b), "some padstack may go there");
    assertNull(named.padstackNames(a));
    assertEquals(Set.of("SMALL"), named.padstackNames(b));
  }
}

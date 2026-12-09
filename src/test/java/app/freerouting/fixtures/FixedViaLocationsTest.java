package app.freerouting.fixtures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.freerouting.autoroute.AutorouteAttemptState;
import app.freerouting.autoroute.maze.AutorouteControl;
import app.freerouting.board.facade.RoutingBoard;
import app.freerouting.board.model.items.Item;
import app.freerouting.board.model.items.Via;
import app.freerouting.board.model.structure.FixedState;
import app.freerouting.core.BoardSettingsApplier;
import app.freerouting.core.RoutingJob;
import app.freerouting.datastructures.TimeLimit;
import app.freerouting.drc.DesignRulesChecker;
import app.freerouting.geometry.planar.IntPoint;
import app.freerouting.io.specctra.DsnTestFixtures;
import app.freerouting.settings.DesignRulesCheckerSettings;
import app.freerouting.settings.sources.DefaultSettings;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.TreeSet;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@code router.via_locations}: vias only on a fixed list of locations (e.g. the holes of a PCB
 * blank with a fixed via grid). Uses the small two-layer board of issue 1017: a front pad, a back
 * pad, and a back-side trace between them, so the connection needs one via right of that trace.
 */
class FixedViaLocationsTest {

  @TempDir Path tempDir;

  private static RoutingBoard load() throws IOException {
    RoutingBoard board = DsnTestFixtures.loadBoard("Issue1017-via-competing-goal.dsn");
    board.awaitPostLoad();
    return board;
  }

  private void applyLocations(RoutingBoard board, String content) throws IOException {
    Path file = tempDir.resolve("vias.txt");
    Files.writeString(file, content);
    RoutingJob job = new RoutingJob(UUID.randomUUID());
    job.routerSettings = new DefaultSettings().getSettings();
    job.routerSettings.viaLocationsFile = file.toString();
    new BoardSettingsApplier().applyViaLocations(board, job);
  }

  private static AutorouteAttemptState route(RoutingBoard board) {
    int routeNet = board.rules.nets.get("ROUTE", 1).netNumber;
    var settings = new DefaultSettings().getSettings();
    settings.applyBoardSpecificOptimizations(board);
    settings.setAutomaticNeckdown(false);
    var costs =
        new AutorouteControl.ExpansionCostFactor[] {
          new AutorouteControl.ExpansionCostFactor(1, 1),
          new AutorouteControl.ExpansionCostFactor(1, 1)
        };
    var control = new AutorouteControl(board, routeNet, settings, 50, costs);
    control.ripupAllowed = false;
    control.removeUnconnectedVias = true;
    var source =
        board.getPins().stream()
            .filter(pin -> pin.componentName().equals("SOURCE"))
            .findFirst()
            .orElseThrow();
    board.startMarkingChangedArea();
    var engine =
        board.initAutoroute(
            routeNet, control.traceClearanceClassIndex, null, new TimeLimit(10000), false);
    return engine.autorouteConnection(
            source.getConnectedSet(routeNet),
            source.getUnconnectedSet(routeNet),
            control,
            new TreeSet<Item>(),
            new LinkedHashMap<>())
        .state;
  }

  private static IntPoint toBoard(RoutingBoard board, double x, double y) {
    return board.communication.coordinateTransform.dsnToBoard(new double[] {x, y}).round();
  }

  @Test
  void viaLandsExactlyOnTheOnlyAllowedLocationAndIsShoveFixed() throws IOException {
    RoutingBoard board = load();
    applyLocations(board, "# x y in DSN units\n\n13000 2500\n");
    assertEquals(1, board.rules.getViaLocations().size());

    assertEquals(AutorouteAttemptState.ROUTED, route(board));

    assertEquals(1, board.getVias().size());
    Via via = board.getVias().iterator().next();
    assertEquals(toBoard(board, 13000, 2500), via.getCenter());
    assertEquals(FixedState.SHOVE_FIXED, via.getFixedState());
    assertTrue(via.isRoutable(), "a rip-up may still remove the via");
    var drc = new DesignRulesChecker(board, new DesignRulesCheckerSettings());
    drc.calculateAllIncompletes();
    assertEquals(0, drc.getIncompleteCount(board.rules.nets.get("ROUTE", 1).netNumber));
    assertTrue(drc.getAllClearanceViolations().isEmpty());
  }

  @Test
  void noViaWhenNoAllowedLocationCanConnect() throws IOException {
    RoutingBoard board = load();
    // left of the back-side trace: a via there cannot reach the back pad without a rip-up
    applyLocations(board, "7000 5000\n");

    assertNotEquals(AutorouteAttemptState.ROUTED, route(board));
    assertTrue(board.getVias().isEmpty());
  }

  @Test
  void withoutTheSettingViasAreUnrestrictedAndUnfixed() throws IOException {
    RoutingBoard board = load();
    RoutingJob job = new RoutingJob(UUID.randomUUID());
    job.routerSettings = new DefaultSettings().getSettings();
    new BoardSettingsApplier().applyViaLocations(board, job);
    assertEquals(null, board.rules.getViaLocations());

    assertEquals(AutorouteAttemptState.ROUTED, route(board));

    assertEquals(1, board.getVias().size());
    Via via = board.getVias().iterator().next();
    assertEquals(FixedState.UNFIXED, via.getFixedState());
    assertNotEquals(toBoard(board, 13000, 2500), via.getCenter());
  }
}

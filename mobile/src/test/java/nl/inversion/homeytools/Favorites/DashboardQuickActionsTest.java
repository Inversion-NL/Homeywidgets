package nl.inversion.homeytools.Favorites;

import org.junit.Test;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;

public class DashboardQuickActionsTest {
    private static DashboardFavorite event(String scope, String id, String name) {
        return new DashboardFavorite(scope, 1, DashboardFavorite.TYPE_REST_EVENT, name, id);
    }
    private static DashboardFavorite refresh() {
        return new DashboardFavorite(1, DashboardFavorite.TYPE_REFRESH, "Sync now", null);
    }

    @Test public void showsCurrentNamesInSavedOrderWithoutDuplicatesOrLegacy() {
        List<DashboardFavorite> saved = Arrays.asList(event("homey", "b", "Old"),
                refresh(), event("homey", "a", "Old"), event("homey", "a", "Old"),
                new DashboardFavorite(5, DashboardFavorite.TYPE_EVENT, "Legacy", "a"));
        List<DashboardFavorite> shown = DashboardQuickActions.visible(saved,
                Arrays.asList(event("homey", "a", "Renamed"), event("homey", "b", "B")));
        assertEquals(3, shown.size());
        assertEquals("b", shown.get(0).getEventId());
        assertEquals(DashboardFavorite.TYPE_REFRESH, shown.get(1).getType());
        assertEquals("Renamed", shown.get(2).getText());
    }

    @Test public void hidesRevokedOrOtherInstallationAndEditorCanRemoveThem() {
        DashboardFavorite old = event("old", "a", "A");
        DashboardFavorite revoked = event("current", "b", "B");
        List<DashboardFavorite> original = Arrays.asList(old, revoked, refresh());
        List<DashboardFavorite> assigned = Arrays.asList(event("current", "a", "A"));
        assertEquals(1, DashboardQuickActions.visible(original, assigned).size());
        List<DashboardFavorite> preserved = DashboardQuickActions.save(original, original);
        assertEquals(3, preserved.size());
        List<DashboardFavorite> removed = DashboardQuickActions.save(original,
                Arrays.asList(refresh()));
        assertEquals(1, removed.size());
    }

    @Test public void limitsVisibleActionsToTen() {
        List<DashboardFavorite> saved = new ArrayList<>();
        List<DashboardFavorite> assigned = new ArrayList<>();
        saved.add(refresh());
        for (int i = 0; i < 12; i++) {
            DashboardFavorite item = event("homey", "id" + i, "Event " + i);
            saved.add(item);
            assigned.add(item);
        }
        assertEquals(10, DashboardQuickActions.visible(saved, assigned).size());
    }
}

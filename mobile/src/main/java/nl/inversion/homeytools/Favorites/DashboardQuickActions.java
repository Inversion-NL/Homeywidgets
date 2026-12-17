package nl.inversion.homeytools.Favorites;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Applies the verified catalog to locally saved dashboard preferences. */
public final class DashboardQuickActions {
    private DashboardQuickActions() {}

    /** Returns at most ten ordered, distinct actions from the current assigned catalog. */
    public static List<DashboardFavorite> visible(List<DashboardFavorite> saved,
            List<DashboardFavorite> assigned) {
        List<DashboardFavorite> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (DashboardFavorite favorite : saved) {
            if (result.size() == 10) break;
            if (DashboardFavorite.TYPE_REFRESH.equals(favorite.getType())) {
                if (seen.add("refresh")) result.add(favorite);
            } else if (DashboardFavorite.TYPE_REST_EVENT.equals(favorite.getType())) {
                for (DashboardFavorite action : assigned) {
                    if (DashboardFavorite.TYPE_REST_EVENT.equals(action.getType())
                            && Objects.equals(favorite.getScope(), action.getScope())
                            && Objects.equals(favorite.getEventId(), action.getEventId())
                            && seen.add("event:" + action.getEventId())) {
                        result.add(action);
                        break;
                    }
                }
            }
        }
        return result;
    }

    /** Saves the editor's complete selection while retaining dormant legacy records. */
    public static List<DashboardFavorite> save(List<DashboardFavorite> original,
            List<DashboardFavorite> edited) {
        List<DashboardFavorite> result = new ArrayList<>(edited);
        for (DashboardFavorite old : original) {
            if (!DashboardFavorite.TYPE_REST_EVENT.equals(old.getType())
                    && !DashboardFavorite.TYPE_REFRESH.equals(old.getType())) result.add(old);
        }
        return result;
    }
}

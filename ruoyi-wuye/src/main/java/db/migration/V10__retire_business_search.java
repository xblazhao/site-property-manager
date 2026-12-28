package db.migration;

import java.sql.SQLException;
import java.sql.Statement;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/** Leave V9's access generation in place. Do not require DROP on a production business schema. */
public final class V10__retire_business_search extends BaseJavaMigration {
    private static final String SEARCH_MENU =
            "(menu_id=60 AND perms='wuye:search:access') OR (menu_id=61 AND perms='wuye:search:list')";

    @Override
    public void migrate(Context context) throws SQLException {
        try (Statement sql = context.getConnection().createStatement()) {
            sql.executeUpdate("DELETE FROM sys_role_menu WHERE menu_id IN (SELECT menu_id FROM sys_menu WHERE " + SEARCH_MENU + ")");
            sql.executeUpdate("DELETE FROM sys_menu WHERE " + SEARCH_MENU);
            sql.executeUpdate("UPDATE wuye_access_version SET generation=UUID() WHERE id=1");
            try {
                sql.executeUpdate("DROP TABLE IF EXISTS wuye_search_queue");
            } catch (SQLException denied) {
                // MySQL ER_TABLEACCESS_DENIED_ERROR. v3.0's documented app account may delete rows only.
                if (denied.getErrorCode() != 1142) throw denied;
                sql.executeUpdate("DELETE FROM wuye_search_queue");
            }
        }
    }
}

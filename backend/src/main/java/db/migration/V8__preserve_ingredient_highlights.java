package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** Snapshot the guest menu's legacy highlights once, before admin editing starts. */
public class V8__preserve_ingredient_highlights extends BaseJavaMigration {
    private static final List<String> HIGHLIGHTS = List.of(
            "thịt chó", "bò", "gà", "lợn rừng", "cá hồi", "chanh", "hành tây", "bắp chuối",
            "đậu phộng", "mè rang", "tiêu đen", "khoai tây", "cơm", "tôm", "mực", "nghêu",
            "trứng", "lạp xưởng", "đậu hà lan", "riềng", "mẻ", "đào", "cam", "sả", "hạt sen",
            "long nhãn", "đường phèn");

    @Override
    public void migrate(Context context) throws SQLException {
        var connection = context.getConnection();
        try (var read = connection.prepareStatement(
                    "SELECT id, name, COALESCE(description, '') FROM menu_items WHERE ingredients IS NULL");
             var rows = read.executeQuery();
             var write = connection.prepareStatement(
                    "UPDATE menu_items SET ingredients = ? WHERE id = ? AND ingredients IS NULL")) {
            while (rows.next()) {
                String text = rows.getString(2) + " " + rows.getString(3);
                String words = " " + text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{M}]+", " ") + " ";
                String ingredients = HIGHLIGHTS.stream()
                        .filter(term -> words.contains(" " + term + " "))
                        .collect(Collectors.joining("\n"));
                if (!ingredients.isEmpty()) {
                    write.setString(1, ingredients);
                    write.setLong(2, rows.getLong(1));
                    write.addBatch();
                }
            }
            write.executeBatch();
        }
    }
}

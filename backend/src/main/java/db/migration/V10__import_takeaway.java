package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.UUID;
import java.util.regex.Pattern;

public class V10__import_takeaway extends BaseJavaMigration {
    @Override
    public void migrate(Context context) throws SQLException {
        var db = context.getConnection();
        var format = Pattern.compile("([1-9][0-9]?) × (.+) · ([0-9]+[.]?[0-9]{0,2}) ₫/phần · Mang về");
        try (var read = db.prepareStatement("SELECT id, details FROM guest_requests WHERE kind='ORDER' AND tracking_code IS NULL");
             var dish = db.prepareStatement("SELECT id, name FROM menu_items WHERE name=? AND price=?");
             var line = db.prepareStatement("INSERT INTO guest_request_items(request_id,menu_item_id,item_name,quantity,unit_price) VALUES (?,?,?,?,?)");
             var update = db.prepareStatement("UPDATE guest_requests SET tracking_code=? WHERE id=?");
             var rows = read.executeQuery()) {
            while (rows.next()) {
                var match = format.matcher(rows.getString("details").lines().findFirst().orElse(""));
                if (!match.matches()) continue;
                var price = new BigDecimal(match.group(3));
                dish.setString(1, match.group(2));
                dish.setBigDecimal(2, price);
                try (var found = dish.executeQuery()) {
                    if (!found.next() || !found.getString(2).equals(match.group(2))) continue;
                    long item = found.getLong(1);
                    if (found.next()) continue;
                    long id = rows.getLong(1);
                    line.setLong(1, id);
                    line.setLong(2, item);
                    line.setString(3, match.group(2));
                    line.setInt(4, Integer.parseInt(match.group(1)));
                    line.setBigDecimal(5, price);
                    line.executeUpdate();
                    update.setString(1, "MV-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase());
                    update.setLong(2, id);
                    update.executeUpdate();
                }
            }
        }
    }
}

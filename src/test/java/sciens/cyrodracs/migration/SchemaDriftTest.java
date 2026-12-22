package sciens.cyrodracs.migration;

import jakarta.persistence.Column;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.metamodel.EntityType;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.persister.entity.AbstractEntityPersister;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import javax.sql.DataSource;
import java.lang.reflect.Field;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Schema drift (lenses.md L18.19, phase P1) in the demo: the framework half
 * of a split class (playground phase D6b, model v5 4.5 and 5.6). The demo's
 * schema comes from its dump {@code db/demo.sql} (plus the framework V
 * scripts newer than it), never from Hibernate ({@code ddl-auto=none}), so
 * the test database built from the dump is the reference.
 *
 * <p>(a) Every table and column the entities map (the demo's and the
 * framework's) exists in the dump: a forgotten column after a model change
 * fails here (model v5 5.5; {@code db/demo-db.sh add-column} adds it). (b)
 * Every index and unique constraint the entities declare ({@code @Index},
 * {@code @UniqueConstraint}, {@code @Column(unique = true)}) exists with the
 * same columns: Hibernate does not add unique constraints to existing SQLite
 * tables. photracs keeps its own check of its snapshot against its entities
 * ({@code photracs.guards.SchemaDriftTest}).
 */
@SpringBootTest
class SchemaDriftTest {

    @Autowired DataSource dataSource;
    @Autowired EntityManagerFactory emf;

    @Test
    void everyMappedColumnExistsInTheDump() throws Exception {
        Set<String> inDb;
        try (Connection c = dataSource.getConnection()) {
            inDb = columns(c);
        }
        SessionFactoryImplementor sf = emf.unwrap(SessionFactoryImplementor.class);
        Set<String> mapped = new TreeSet<>();
        for (EntityType<?> type : emf.getMetamodel().getEntities()) {
            AbstractEntityPersister p = (AbstractEntityPersister)
                    sf.getMappingMetamodel().getEntityDescriptor(type.getJavaType());
            String table = unquote(p.getTableName());
            for (String col : p.getIdentifierColumnNames()) mapped.add(table + "." + unquote(col));
            for (int i = 0; i < p.getPropertyNames().length; i++) {
                for (String col : p.getPropertyColumnNames(i)) {
                    if (col != null) mapped.add(table + "." + unquote(col));
                }
            }
        }
        assertTrue(mapped.size() > 50, "mapped columns found: " + mapped);
        Set<String> missing = new TreeSet<>(mapped);
        missing.removeAll(inDb);
        assertEquals(Set.of(), missing, "columns the entities map but the dump lacks: db/demo-db.sh add-column (model v5 5.5)");
    }

    @Test
    void everyDeclaredIndexExistsInTheDatabase() throws Exception {
        List<String> missing = new ArrayList<>();
        // the test database: built from the dump, Hibernate changes nothing (ddl-auto=none)
        try (Connection c = dataSource.getConnection()) {
            Set<String> indexes = indexes(c);
            for (EntityType<?> type : emf.getMetamodel().getEntities()) {
                Class<?> cls = type.getJavaType();
                Table table = cls.getAnnotation(Table.class);
                String name = table != null && !table.name().isEmpty()
                        ? table.name().toLowerCase(Locale.ROOT) : snake(cls.getSimpleName());
                List<String[]> declared = new ArrayList<>();   // {name or "", "unique"|"index", columns}
                if (table != null) {
                    for (Index i : table.indexes()) {
                        declared.add(new String[]{i.name(), i.unique() ? "unique" : "index", columnList(i.columnList())});
                    }
                    for (UniqueConstraint u : table.uniqueConstraints()) {
                        declared.add(new String[]{u.name(), "unique", columnList(String.join(",", u.columnNames()))});
                    }
                }
                for (Field f : cls.getDeclaredFields()) {
                    Column col = f.getAnnotation(Column.class);
                    if (col != null && col.unique()) {
                        declared.add(new String[]{"", "unique", (col.name().isEmpty() ? snake(f.getName()) : col.name())
                                .toLowerCase(Locale.ROOT)});
                    }
                }
                for (String[] d : declared) {
                    String key = name + " " + d[1] + " (" + d[2] + ")";
                    boolean found = indexes.stream().anyMatch(ix -> ix.endsWith("|" + key)
                            && (d[0].isEmpty() || ix.startsWith(d[0].toLowerCase(Locale.ROOT) + "|")));
                    if (!found) {
                        missing.add((d[0].isEmpty() ? "" : d[0] + ": ") + key);
                    }
                }
            }
        }
        assertEquals(List.of(), missing, "indexes the entities declare but the dump lacks (db/demo-db.sh add-column, model v5 1.3, 5.5)");
    }

    private static String unquote(String name) {
        return name.replace("`", "").replace("\"", "").toLowerCase(Locale.ROOT);
    }

    private static String columnList(String list) {
        return Arrays.stream(list.split(","))
                .map(s -> s.trim().split("\\s+")[0].toLowerCase(Locale.ROOT))
                .reduce((a, b) -> a + "," + b).orElse("");
    }

    private static String snake(String camel) {
        return camel.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT);
    }

    /** "table.column" of every table. */
    static Set<String> columns(Connection c) throws SQLException {
        Set<String> out = new TreeSet<>();
        try (ResultSet rs = c.createStatement().executeQuery(
                "SELECT m.name, p.name FROM sqlite_master m, pragma_table_info(m.name) p"
                        + " WHERE m.type = 'table' AND m.name NOT LIKE 'sqlite_%'")) {
            while (rs.next()) out.add(rs.getString(1).toLowerCase(Locale.ROOT) + "." + rs.getString(2).toLowerCase(Locale.ROOT));
        }
        return out;
    }

    /** "index|table unique|index (col,col)" of every index, autoindexes included. */
    private static Set<String> indexes(Connection c) throws SQLException {
        Set<String> out = new TreeSet<>();
        List<String[]> list = new ArrayList<>();
        try (ResultSet rs = c.createStatement().executeQuery(
                "SELECT m.name, l.name, l.\"unique\" FROM sqlite_master m, pragma_index_list(m.name) l"
                        + " WHERE m.type = 'table'")) {
            while (rs.next()) list.add(new String[]{rs.getString(1), rs.getString(2), rs.getString(3)});
        }
        for (String[] ix : list) {
            List<String> cols = new ArrayList<>();
            try (ResultSet rs = c.createStatement().executeQuery(
                    "SELECT name FROM pragma_index_info('" + ix[1].replace("'", "''") + "') ORDER BY seqno")) {
                while (rs.next()) cols.add(String.valueOf(rs.getString(1)).toLowerCase(Locale.ROOT));
            }
            String key = ix[0].toLowerCase(Locale.ROOT) + " " + ("1".equals(ix[2]) ? "unique" : "index")
                    + " (" + String.join(",", cols) + ")";
            out.add(ix[1].toLowerCase(Locale.ROOT) + "|" + key);
        }
        return out;
    }
}

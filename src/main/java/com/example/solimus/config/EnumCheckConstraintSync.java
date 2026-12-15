package com.example.solimus.config;

import jakarta.persistence.EntityManagerFactory;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.metamodel.mapping.BasicValuedModelPart;
import org.hibernate.type.SqlTypes;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Recale, au démarrage et sur PostgreSQL uniquement, les contraintes CHECK des colonnes enum
 * ({@code @Enumerated(STRING)}) sur les valeurs actuelles du code.
 * <p>
 * Hibernate crée {@code <table>_<colonne>_check CHECK (colonne IN ('A','B'))} à la création d'une table, mais
 * {@code ddl-auto=update} ne la modifie jamais : une valeur ajoutée plus tard à l'enum (ex. RechargeOrigin
 * PAIEMENT_EN_LIGNE) est alors refusée par la base (DataIntegrityViolationException, erreur 500).
 * <p>
 * Une contrainte n'est remplacée que s'il lui manque une valeur de l'enum ; la nouvelle est posée en
 * {@code NOT VALID} (elle s'applique aux nouvelles lignes, sans relire les lignes existantes). Idempotent.
 * En cas d'échec (droit ALTER manquant), une ligne ERROR donne les requêtes à exécuter à la main.
 */
@Slf4j
@Component
public class EnumCheckConstraintSync {

    private static final Pattern LITERAL = Pattern.compile("'((?:[^']|'')*)'");

    private final JdbcTemplate jdbcTemplate;
    private final EntityManagerFactory entityManagerFactory;

    public EnumCheckConstraintSync(JdbcTemplate jdbcTemplate, EntityManagerFactory entityManagerFactory) {
        this.jdbcTemplate = jdbcTemplate;
        this.entityManagerFactory = entityManagerFactory;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void sync() {
        try {
            String product = jdbcTemplate.execute((java.sql.Connection c) -> c.getMetaData().getDatabaseProductName());
            if (product == null || !product.toLowerCase(Locale.ROOT).contains("postgres")) {
                return;
            }
        } catch (Exception e) {
            log.warn("Recalage des contraintes enum ignoré : base non identifiée ({})", e.getMessage());
            return;
        }
        int fixed = 0;
        for (EnumColumn column : enumColumns()) {
            try {
                fixed += syncColumn(column);
            } catch (Exception e) {
                log.error("Contrainte CHECK de {}.{} non recalée ({}) : les nouvelles valeurs {} peuvent être refusées.",
                        column.table(), column.column(), e.getMessage(), column.values());
            }
        }
        if (fixed > 0) {
            log.info("{} contrainte(s) CHECK de colonnes enum recalée(s) sur les valeurs actuelles du code.", fixed);
        }
    }

    record EnumColumn(String table, String column, List<String> values) {}

    /** Colonnes enum stockées en texte, d'après le modèle Hibernate (table, colonne, valeurs actuelles). */
    private Collection<EnumColumn> enumColumns() {
        Map<String, EnumColumn> columns = new LinkedHashMap<>();
        SessionFactoryImplementor sessionFactory = entityManagerFactory.unwrap(SessionFactoryImplementor.class);
        sessionFactory.getMappingMetamodel().forEachEntityDescriptor(persister ->
                persister.forEachAttributeMapping(attribute -> {
                    if (!(attribute instanceof BasicValuedModelPart basic)) return;
                    Class<?> javaType = basic.getJavaType().getJavaTypeClass();
                    if (javaType == null || !javaType.isEnum()) return;
                    int sqlType = basic.getJdbcMapping().getJdbcType().getDefaultSqlTypeCode();
                    if (!SqlTypes.isCharacterOrClobType(sqlType)) return; // ORDINAL : pas de liste de noms
                    List<String> values = Arrays.stream(javaType.getEnumConstants())
                            .map(constant -> ((Enum<?>) constant).name())
                            .toList();
                    String table = unquote(basic.getContainingTableExpression());
                    String column = unquote(basic.getSelectionExpression());
                    columns.putIfAbsent(table + "." + column, new EnumColumn(table, column, values));
                }));
        return columns.values();
    }

    private int syncColumn(EnumColumn column) {
        List<Map<String, Object>> constraints = jdbcTemplate.queryForList("""
                SELECT c.conname AS name, pg_get_constraintdef(c.oid) AS def
                FROM pg_constraint c
                JOIN pg_class t ON t.oid = c.conrelid
                JOIN pg_namespace n ON n.oid = t.relnamespace
                JOIN pg_attribute a ON a.attrelid = t.oid AND a.attnum = c.conkey[1]
                WHERE c.contype = 'c' AND n.nspname = current_schema()
                  AND t.relname = ? AND a.attname = ? AND array_length(c.conkey, 1) = 1
                """, column.table(), column.column());
        int fixed = 0;
        for (Map<String, Object> constraint : constraints) {
            String name = (String) constraint.get("name");
            String definition = (String) constraint.get("def");
            // Uniquement les contraintes « liste de valeurs » posées pour un enum
            if (definition == null || !(definition.contains("ANY (ARRAY[") || definition.contains(" IN ("))) continue;
            Set<String> allowed = new HashSet<>();
            Matcher matcher = LITERAL.matcher(definition);
            while (matcher.find()) allowed.add(matcher.group(1).replace("''", "'"));
            if (allowed.containsAll(column.values())) continue;

            String list = column.values().stream()
                    .map(v -> "'" + v.replace("'", "''") + "'")
                    .collect(Collectors.joining(", "));
            String drop = "ALTER TABLE " + quote(column.table()) + " DROP CONSTRAINT " + quote(name);
            String add = "ALTER TABLE " + quote(column.table()) + " ADD CONSTRAINT " + quote(name)
                    + " CHECK (" + quote(column.column()) + " IN (" + list + ")) NOT VALID";
            try {
                jdbcTemplate.execute(drop + "; " + add);
            } catch (Exception e) {
                throw new IllegalStateException(e.getMessage() + " — à exécuter sur la base : " + drop + "; " + add + ";", e);
            }
            List<String> added = column.values().stream().filter(v -> !allowed.contains(v)).toList();
            log.info("Contrainte {} recalée : valeur(s) ajoutée(s) {}", name, added);
            fixed++;
        }
        return fixed;
    }

    private static String unquote(String identifier) {
        if (identifier == null) return null;
        String s = identifier.trim();
        if (s.length() > 1 && s.startsWith("\"") && s.endsWith("\"")) s = s.substring(1, s.length() - 1);
        return s;
    }

    private static String quote(String identifier) {
        return "\"" + identifier.replace("\"", "\"\"") + "\"";
    }
}

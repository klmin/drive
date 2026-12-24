package com.stowbase;

import static java.util.stream.Collectors.toMap;
import static org.assertj.core.api.Assertions.assertThat;

import com.stowbase.jooq.DefaultSchema;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.jooq.Named;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.ApplicationModule;

/**
 * 테이블 소유 모듈 검사 — import 만 보는 {@link ModularityTest} 는 SQL 로 다른 모듈의 테이블을 읽고 쓰는 것을 잡지 못한다.
 *
 * <ul>
 *   <li>쓰기는 소유 모듈만 한다
 *   <li>읽기(조인)는 소유 모듈을 참조할 수 있는 모듈만 한다. 허용 방향은 {@code package-info} 의 {@code @ApplicationModule} 을 따른다
 * </ul>
 *
 * 소스의 글자를 본다(jOOQ 상수·네이티브 SQL·JPQL). 실수를 막는 용도라 다음은 잡지 못한다: 문자열을 이어 붙여 만든 테이블 이름,
 * 다른 메서드의 인자로 넘긴 테이블에 쓰는 것, 조회한 레코드를 다른 변수·메서드로 옮겨 저장하는 것.
 */
@DisplayName("테이블 소유 모듈")
class TableOwnershipTest {

    private static final Path SOURCE = Path.of("src/main/java/com/stowbase");

    /** 엔티티가 없는 테이블의 소유 모듈. 엔티티가 있으면 엔티티가 있는 모듈이 소유한다 */
    private static final Map<String, List<String>> TABLES_WITHOUT_ENTITY = Map.of(
            "common", List.of("tb_outbox_event"),
            "audit", List.of("tb_audit_log"),
            "identity", List.of("oauth2_authorization", "oauth2_authorization_consent", "oauth2_registered_client"),
            "notification", List.of("tb_mail"),
            "drive", List.of("tb_resource_tag", "tb_storage_deletion", "tb_upload_session"),
            "content",
                    List.of(
                            "tb_ai_conversation",
                            "tb_ai_turn",
                            "tb_document_chunk",
                            "tb_document_index",
                            "tb_document_summary",
                            "tb_malware_scan",
                            "tb_ocr_turn",
                            "tb_pii_scan",
                            "tb_thumbnail"));

    private static final Pattern COMMENT = Pattern.compile("(?<=^|\\s)(?:/\\*.*?\\*/|//[^\\n]*)", Pattern.DOTALL);
    private static final Pattern ENTITY =
            Pattern.compile("@Table\\(\\s*name = \"(\\w+)\".*?\\bclass (\\w+)", Pattern.DOTALL);
    private static final Pattern ALIAS = Pattern.compile("\\b(\\w+) =\\s+(?:Tables\\.)?((?:TB|OAUTH2)_\\w+)");
    private static final Pattern WORD = Pattern.compile("\\w+");
    private static final Pattern JPQL_ENTITY =
            Pattern.compile("\\b(?:from|join|update|into|FROM|JOIN|UPDATE|INTO)\\s+([A-Z]\\w+)");
    private static final Pattern WRITE =
            Pattern.compile("\\b(?:(?:insertInto|mergeInto|newRecord|deleteFrom|update|delete)\\("
                    + "|(?:insert\\s+into|merge\\s+into|delete\\s+from|update|INSERT\\s+INTO|MERGE\\s+INTO|DELETE\\s+FROM|UPDATE)\\s)"
                    + "\\s*(?:Tables\\.)?(\\w+)");

    private static final Pattern NEW_RECORD = Pattern.compile("\\bnew\\s+(\\w+)Record\\(");
    private static final String STORE = "(?:store|insert|update|merge|delete)";
    /** 조회한 레코드를 그 자리에서 저장 — {@code r -> r.store()}·{@code TbUserRecord::store} */
    private static final String STORE_EACH = "(?:\\." + STORE + "\\(\\)|::" + STORE + "\\b)";
    /** 레코드를 돌려주는 조회 — 테이블과 그 문장의 나머지 */
    private static final Pattern RECORD_QUERY =
            Pattern.compile("\\b(?:selectFrom|fetch\\w*)\\(\\s*(?:Tables\\.)?(\\w+)([^;]*)");
    /** 타입을 적은 레코드 변수 — {@code TbUserRecord user}·{@code List<TbUserRecord> users} */
    private static final Pattern RECORD_VARIABLE = Pattern.compile("\\b(\\w+)Record>*\\s+(\\w+)\\s*([=;:,)])");

    private static final Pattern ASSIGNED = Pattern.compile("(\\w+)\\s*=[^=]");

    private final Map<String, String> sources = readSources();
    private final Map<String, String> tableByEntity = new HashMap<>();
    private final Map<String, String> ownerByTable = new HashMap<>();
    /** jOOQ 생성 클래스 이름 → 테이블 */
    private final Map<String, String> tableByClass = DefaultSchema.DEFAULT_SCHEMA.getTables().stream()
            .collect(toMap(table -> table.getClass().getSimpleName(), Named::getName));

    TableOwnershipTest() {
        TABLES_WITHOUT_ENTITY.forEach((module, tables) -> tables.forEach(table -> ownerByTable.put(table, module)));
        sources.forEach((path, source) -> {
            var entity = ENTITY.matcher(source);
            while (entity.find()) {
                ownerByTable.put(entity.group(1), moduleOf(path));
                tableByEntity.put(entity.group(2), entity.group(1));
            }
        });
    }

    @Test
    @DisplayName("모든 테이블은 소유 모듈이 있다 — 엔티티 없이 테이블을 추가하면 TABLES_WITHOUT_ENTITY 에 적는다")
    void everyTableHasOwner() {
        assertThat(ownerByTable.keySet()).containsExactlyInAnyOrderElementsOf(tableByClass.values());
    }

    @Test
    @DisplayName("다른 모듈의 테이블에 쓰지 않고, 참조할 수 없는 모듈의 테이블을 읽지 않는다")
    void modulesRespectTableOwners() {
        var violations = new TreeSet<String>();
        sources.forEach((path, source) -> violations.addAll(violations(path, source)));

        assertThat(violations).isEmpty();
    }

    @Test
    @DisplayName("검사가 jOOQ·네이티브 SQL·JPQL 의 거꾸로 읽기와 남의 테이블 쓰기를 잡는다")
    void detectsViolations() {
        assertThat(violations("identity/A.java", "dsl.selectFrom(TB_SHARE)"))
                .containsExactly("identity/A.java 읽기 tb_share");
        assertThat(violations("identity/A.java", "TbShare s;")).containsExactly("identity/A.java 읽기 tb_share");
        assertThat(violations("platform/A.java", "\"select 1 from tb_user\""))
                .containsExactly("platform/A.java 읽기 tb_user");
        assertThat(violations("notification/A.java", "\"select n from Notification n join Resource r\""))
                .containsExactly("notification/A.java 읽기 tb_resource");

        assertThat(violations("drive/A.java", "dsl.update(TB_USER)")).containsExactly("drive/A.java 쓰기 tb_user");
        assertThat(violations("drive/A.java", "var u = TB_USER.as(\"u\"); dsl.deleteFrom(u)"))
                .containsExactly("drive/A.java 쓰기 tb_user");
        assertThat(violations("drive/A.java", "new TbUserRecord()")).containsExactly("drive/A.java 쓰기 tb_user");
        assertThat(violations("drive/A.java", "var record = dsl.newRecord(TB_USER);"))
                .containsExactly("drive/A.java 쓰기 tb_user");
        assertThat(violations("mcp/A.java", "\"delete from tb_user\"")).containsExactly("mcp/A.java 쓰기 tb_user");
        assertThat(violations("content/A.java", "\"update User u set u.name = ''\""))
                .containsExactly("content/A.java 쓰기 tb_user");

        assertThat(violations("drive/A.java", "List<TbUserRecord> users = find(); users.forEach(TbUserRecord::store);"))
                .containsExactly("drive/A.java 쓰기 tb_user");
        assertThat(violations("drive/A.java", "TbUserRecord user = find(); user.setName(name); user.update();"))
                .containsExactly("drive/A.java 쓰기 tb_user");
        assertThat(violations("drive/A.java", "List<TbUserRecord> users = find(); dsl.batchUpdate(users).execute();"))
                .containsExactly("drive/A.java 쓰기 tb_user");
        assertThat(violations(
                        "drive/A.java",
                        "var user = dsl.selectFrom(TB_USER).fetchOne(); user.setName(name); user.store();"))
                .containsExactly("drive/A.java 쓰기 tb_user");
        assertThat(violations(
                        "drive/A.java", "var users = dsl.fetch(TB_USER, active); dsl.batchStore(users).execute();"))
                .containsExactly("drive/A.java 쓰기 tb_user");
        assertThat(violations("drive/A.java", "dsl.selectFrom(TB_USER).fetch().forEach(user -> user.delete());"))
                .containsExactly("drive/A.java 쓰기 tb_user");
        assertThat(violations("drive/A.java", "void save(TbUserRecord user) { user.store(); }"))
                .containsExactly("drive/A.java 쓰기 tb_user");
        assertThat(violations("identity/A.java", "TbShareRecord share = find();"))
                .containsExactly("identity/A.java 읽기 tb_share");

        assertThat(violations("drive/A.java", "List<TbUserRecord> users = dsl.selectFrom(TB_USER).fetch();"))
                .isEmpty();
        assertThat(
                        violations(
                                "drive/A.java",
                                "var user = dsl.selectFrom(TB_USER).fetchOne(); var file = dsl.newRecord(TB_RESOURCE); file.store();"))
                .isEmpty();
        // 이름이 같아도 다른 메서드의 변수다
        assertThat(violations("drive/A.java", """
                void read() { var record = dsl.selectFrom(TB_USER).fetchOne(); }
                void write() { var record = dsl.newRecord(TB_RESOURCE); record.store(); }""")).isEmpty();
        assertThat(violations("drive/A.java", """
                void read(TbUserRecord record) { log(record.getName()); }
                void write() { TbResourceRecord record = dsl.newRecord(TB_RESOURCE); record.store(); }""")).isEmpty();
        assertThat(violations("drive/A.java", "dsl.select().from(TB_RESOURCE).join(TB_USER)"))
                .isEmpty();
        assertThat(violations("identity/A.java", "dsl.update(TB_USER)")).isEmpty();
        assertThat(violations("drive/A.java", "void update(User user);")).isEmpty();
    }

    private Set<String> violations(String path, String source) {
        String module = moduleOf(path);
        var violations = new TreeSet<String>();
        for (String table : writtenTables(source)) {
            if (!module.equals(ownerByTable.get(table))) {
                violations.add(path + " 쓰기 " + table);
            }
        }
        for (String table : usedTables(source)) {
            if (!canRead(module, ownerByTable.get(table))) {
                violations.add(path + " 읽기 " + table);
            }
        }
        return violations;
    }

    private Set<String> usedTables(String source) {
        var tables = new TreeSet<String>();
        WORD.matcher(source).results().forEach(word -> addIfTable(tables, word.group()));
        tables.addAll(recordTables(source));
        JPQL_ENTITY
                .matcher(source)
                .results()
                .forEach(entity -> addIfPresent(tables, tableByEntity.get(entity.group(1))));
        return tables;
    }

    private Set<String> writtenTables(String source) {
        var tables = new TreeSet<String>();
        WRITE.matcher(source).results().forEach(write -> {
            String target = resolveAlias(source.substring(0, write.start()), write.group(1));
            addIfTable(tables, target);
            if (!write.group().contains("(")) { // update(User user) 같은 메서드 선언은 쓰기가 아니다
                addIfPresent(tables, tableByEntity.get(target));
            }
        });
        NEW_RECORD.matcher(source).results().forEach(record -> addIfPresent(tables, tableByClass.get(record.group(1))));
        RECORD_VARIABLE
                .matcher(source)
                .results()
                .filter(variable ->
                        isStored(variable.group(2), scope(source, variable.end(), !"=;".contains(variable.group(3)))))
                .forEach(variable -> addIfPresent(tables, tableByClass.get(variable.group(1))));
        RECORD_QUERY
                .matcher(source)
                .results()
                .filter(query ->
                        Pattern.compile(STORE_EACH).matcher(query.group(2)).find()
                                || assignedVariable(source, query.start())
                                        .filter(variable -> isStored(variable, scope(source, query.end(), false)))
                                        .isPresent())
                .forEach(query -> addIfTable(tables, resolveAlias(source.substring(0, query.start()), query.group(1))));
        return tables;
    }

    /** 같은 문장에서 조회 결과를 받는 변수 */
    private static Optional<String> assignedVariable(String source, int queryStart) {
        int start = queryStart;
        while (start > 0 && ";{}".indexOf(source.charAt(start - 1)) < 0) {
            start--;
        }
        var assigned = ASSIGNED.matcher(source.substring(start, queryStart));
        return assigned.find() ? Optional.of(assigned.group(1)) : Optional.empty();
    }

    /**
     * 변수를 선언한 뒤 그 변수를 쓸 수 있는 곳 — 선언한 블록이 닫힐 때까지
     *
     * @param header 매개변수나 for 문의 변수라 다음 블록이 닫히면 끝나는지
     */
    private static String scope(String source, int from, boolean header) {
        int depth = header ? -1 : 0;
        for (int i = from; i < source.length(); i++) {
            char c = source.charAt(i);
            if (c == '{') {
                depth++;
            } else if (c == '}' && --depth < 0) {
                return source.substring(from, i);
            }
        }
        return source.substring(from);
    }

    private static boolean isStored(String variable, String scope) {
        return Pattern.compile("\\b" + variable + "\\." + STORE + "\\(\\)"
                        + "|\\b" + variable + "\\.(?:forEach|stream)\\([^;]*" + STORE_EACH
                        + "|\\.batch(?:Store|Insert|Update|Merge|Delete)\\(\\s*" + variable + "\\b")
                .matcher(scope)
                .find();
    }

    /** 생성 레코드 타입({@code TbUserRecord})으로 이름이 나온 테이블 */
    private Set<String> recordTables(String source) {
        var tables = new TreeSet<String>();
        WORD.matcher(source)
                .results()
                .map(word -> word.group())
                .filter(word -> word.endsWith("Record"))
                .forEach(record -> addIfPresent(tables, tableByClass.get(record.substring(0, record.length() - 6))));
        return tables;
    }

    /** 쓰는 곳 앞에서 마지막으로 그 이름에 넣은 테이블 상수. 없으면 이름 그대로 */
    private static String resolveAlias(String before, String name) {
        return ALIAS.matcher(before)
                .results()
                .filter(alias -> alias.group(1).equals(name))
                .reduce((first, last) -> last)
                .map(alias -> alias.group(2))
                .orElse(name);
    }

    private void addIfTable(Set<String> tables, String word) {
        String name = word.toLowerCase();
        if (ownerByTable.containsKey(name) && (word.equals(name) || word.equals(word.toUpperCase()))) {
            tables.add(name);
        }
        addIfPresent(tables, tableByClass.get(word));
    }

    private static void addIfPresent(Set<String> tables, String table) {
        if (table != null) {
            tables.add(table);
        }
    }

    /** 허용 방향을 적지 않은 모듈(mcp·openapi 같은 진입점)은 Modulith 와 같이 제한이 없다 */
    private static boolean canRead(String module, String owner) {
        return module.equals(owner)
                || allowedDependencies(module)
                        .map(allowed -> allowed.contains(owner))
                        .orElse(true);
    }

    private static Optional<List<String>> allowedDependencies(String module) {
        try {
            var declared =
                    Class.forName("com.stowbase." + module + ".package-info").getAnnotation(ApplicationModule.class);
            return Optional.of(List.of(declared.allowedDependencies()));
        } catch (ClassNotFoundException e) {
            return Optional.empty();
        }
    }

    private static String moduleOf(String path) {
        return path.substring(0, path.indexOf('/'));
    }

    private static Map<String, String> readSources() {
        try (var files = Files.walk(SOURCE, Integer.MAX_VALUE)) {
            return files.filter(file -> file.toString().endsWith(".java"))
                    .map(SOURCE::relativize)
                    .filter(file -> file.getNameCount() > 1)
                    .collect(
                            toMap(file -> file.toString().replace('\\', '/'), TableOwnershipTest::readWithoutComments));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String readWithoutComments(Path file) {
        try {
            return COMMENT.matcher(Files.readString(SOURCE.resolve(file))).replaceAll("");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

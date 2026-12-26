package com.stowbase.content.docai.label;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stowbase.abstracts.AbstractMvcTest;
import com.stowbase.common.StowbaseFixtures;
import com.stowbase.common.StowbaseFixtures.Perm;
import com.stowbase.content.docai.repository.DocumentRepository;
import com.stowbase.content.docai.source.DocumentSourceReader;
import com.stowbase.content.docai.tenant.DocumentAiTenantPolicy;
import com.stowbase.drive.resource.insight.DocumentLabels;
import com.stowbase.drive.resource.insight.DocumentTag;
import com.stowbase.drive.resource.insight.DocumentType;
import com.stowbase.identity.security.WithMockUserCustom;
import com.stowbase.identity.tenant.cache.HostTenantCache;
import com.stowbase.identity.user.enums.RoleType;
import com.stowbase.platform.systemconfig.service.SystemConfigService;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 분류 표시·검색 필터의 권한 — HTTP 로 상세와 전체 검색을 부른다. 분류 값은 저장소로 넣는다(파이프라인은 DocumentLabelPipelineIntegrationTest) */
@WithMockUserCustom(userSeq = StowbaseFixtures.ADMIN, roles = "ROLE_USER")
@TestPropertySource(properties = "stowbase.document.embedding.provider=hash")
@Transactional
class DocumentLabelSearchTest extends AbstractMvcTest {

    private static final int ME = StowbaseFixtures.ADMIN;
    private static final DocumentLabels CONTRACT =
            new DocumentLabels(DocumentType.CONTRACT, List.of(DocumentTag.LEGAL, DocumentTag.SALES));

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    SystemConfigService systemConfig;

    @Autowired
    DocumentAiTenantPolicy tenantPolicy;

    @Autowired
    DocumentLabelRepository labelRepository;

    @Autowired
    DocumentRepository documentRepository;

    @Autowired
    DocumentSourceReader sourceReader;

    @Autowired
    HostTenantCache hostTenantCache;

    private StowbaseFixtures fixtures;
    private int owner;

    @BeforeAll
    static void setUp() {
        initBaseUrl("/api/v1/resources");
    }

    @BeforeEach
    void enable() {
        fixtures = StowbaseFixtures.of(jdbc, hostTenantCache);
        owner = fixtures.user(StowbaseFixtures.DEFAULT_TENANT, RoleType.USER, "label-owner");
        documentAi(true);
    }

    @AfterEach
    void evict() {
        tenantPolicy.evict(StowbaseFixtures.DEFAULT_TENANT);
    }

    @Test
    void 종류와_태그로_거르고_상세에_보인다() throws Exception {
        long contract = labelled(ME, null, CONTRACT);
        long report = labelled(ME, null, new DocumentLabels(DocumentType.REPORT, List.of(DocumentTag.SALES)));
        fixtures.file(ME, null, "unlabelled.txt");

        assertThat(search("dt", "CONTRACT")).containsExactly(contract);
        assertThat(search("tg", "SALES")).containsExactlyInAnyOrder(contract, report);
        assertThat(search("tg", "SALES", "tg", "LEGAL")).containsExactly(contract); // 모두 붙은 문서만
        assertThat(search("dt", "REPORT", "tg", "LEGAL")).isEmpty();
        assertThat(search("dt", "CONTRACT", "sk", "없는이름")).isEmpty(); // 다른 조건과 함께
        assertThat(detailType(ME, contract)).isEqualTo("CONTRACT");

        mockMvcPerform(withHost(MockMvcRequestBuilders.get("/api/v1/resources")
                        .param("st", "ALL")
                        .param("dt", "NOT_A_TYPE")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 볼_수_있는_파일만_필터에_걸린다() throws Exception {
        long folder = fixtures.folder(owner, null, "공유폴더");
        long inFolder = labelled(owner, folder, CONTRACT);
        long blocked = labelled(owner, folder, CONTRACT);
        long expired = labelled(owner, null, CONTRACT);
        long notShared = labelled(owner, null, CONTRACT);
        fixtures.shareWith(owner, folder, ME, Perm.VIEW);
        fixtures.shareWith(owner, blocked, ME, new Perm(false, false, false, false, false, false)); // 더 가까운 공유가 보기를 막는다
        long expiredShare = fixtures.shareWith(owner, expired, ME, Perm.VIEW);
        jdbc.update(
                "UPDATE tb_share SET expire_date = CURRENT_TIMESTAMP - interval '1 day' WHERE user_seq = ? AND share_seq = ?",
                owner,
                expiredShare);

        assertThat(search("dt", "CONTRACT")).containsExactly(inFolder);
        assertThat(detailType(owner, inFolder)).isEqualTo("CONTRACT");
        for (long hidden : new long[] {blocked, notShared}) {
            mockMvcPerform(withHost(MockMvcRequestBuilders.get("/api/v1/resources/{seq}", hidden)
                            .param("ss", String.valueOf(owner))))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void 다른_테넌트의_파일은_공유받아도_분류를_보이지_않는다() throws Exception {
        int otherTenant = fixtures.tenantAddresses();
        int outsider = fixtures.user(otherTenant, RoleType.USER, "label-outsider");
        long file = labelled(outsider, null, CONTRACT);
        fixtures.shareWith(outsider, file, ME, Perm.VIEW);

        assertThat(search("sk", "doc-")).contains(file); // 파일은 원래대로 보인다
        assertThat(search("dt", "CONTRACT")).isEmpty();
        assertThat(detailType(outsider, file)).isNull();
    }

    @Test
    void 새_내용이_올라오면_다시_추출하기_전에도_옛_분류가_보이지_않는다() throws Exception {
        long file = labelled(ME, null, CONTRACT);
        jdbc.update(
                "UPDATE tb_resource SET resource_save_name = 'new-key' WHERE user_seq = ? AND resource_seq = ?",
                ME,
                file);

        assertThat(search("dt", "CONTRACT")).isEmpty();
        assertThat(detailType(ME, file)).isNull();
        // 옛 내용을 분류하던 작업이 늦게 끝나도 새 내용에 붙지 않는다
        assertThat(labelRepository.save(ME, file, "new-key", 1, CONTRACT, "v1")).isFalse();
    }

    /** 롤링 배포 중 분류를 모르는 옛 추출기 — content_key 만 바꾼다 */
    @Test
    void 옛_추출기가_내용_key_만_바꿔도_옛_분류가_새_내용에_붙지_않는다() throws Exception {
        long file = labelled(ME, null, CONTRACT);
        for (String sql : List.of(
                "UPDATE tb_resource SET resource_save_name = 'new-key' WHERE user_seq = ? AND resource_seq = ?",
                "UPDATE tb_document_index SET content_key = 'new-key' WHERE user_seq = ? AND resource_seq = ?")) {
            jdbc.update(sql, ME, file);
        }

        assertThat(search("dt", "CONTRACT")).isEmpty();
        assertThat(detailType(ME, file)).isNull();
        assertThat(labelRepository.isLabelled(ME, file, "new-key", "v1")).isFalse(); // 다시 분류한다
        assertThat(labelRepository.findUnlabelled(ME, List.of(file))).containsExactly(file);

        labelRepository.save(ME, file, "new-key", 1, new DocumentLabels(DocumentType.REPORT, List.of()), "v1");
        assertThat(detailType(ME, file)).isEqualTo("REPORT");
        assertThat(labelRepository.findUnlabelled(ME, List.of(file))).isEmpty();
    }

    @Test
    void OCR_로_글자를_더_읽으면_일부만_보고_한_분류를_버리고_다시_분류한다() throws Exception {
        long file = labelled(ME, null, CONTRACT);
        jdbc.update("UPDATE tb_document_index SET text_format = 4 WHERE user_seq = ? AND resource_seq = ?", ME, file);

        documentRepository.discardDerived(sourceReader.find(ME, file).orElseThrow());

        assertThat(detailType(ME, file)).isNull();
        assertThat(labelRepository.isLabelled(ME, file, "label-" + file, ChatModelClassifier.VERSION))
                .isFalse();
        assertThat(labelRepository.save(ME, file, "label-" + file, 3, CONTRACT, "v1"))
                .as("일부 본문을 분류하던 작업이 늦게 끝나도 남지 않는다")
                .isFalse();
        assertThat(labelRepository.save(ME, file, "label-" + file, 4, CONTRACT, "v1"))
                .isTrue();
    }

    @Test
    void 분류하지_않는_제공자가_남긴_빈_분류는_판이_바뀌면_다시_분류할_대상이다() throws Exception {
        long file = labelled(ME, null, DocumentLabels.EMPTY, DocumentClassifier.NONE.version());

        assertThat(detailType(ME, file)).isNull();
        assertThat(labelRepository.isLabelled(ME, file, "label-" + file, "none"))
                .isTrue();
        assertThat(labelRepository.isLabelled(ME, file, "label-" + file, ChatModelClassifier.VERSION))
                .isFalse();
    }

    @ParameterizedTest
    @CsvSource({"1,NAME", "2,NAME", "1,SIZE", "2,SIZE"}) // 크기는 모두 같다 — 정렬 값이 같은 파일 사이도 넘긴다
    void 필터를_걸고_끝까지_넘겨도_빠지거나_겹치지_않는다(int pageSize, String sort) throws Exception {
        long folder = fixtures.folder(owner, null, "공유폴더");
        fixtures.shareWith(owner, folder, ME, Perm.VIEW);
        List<Long> expected = new ArrayList<>();
        for (int i = 0; i < 3; i++) { // 이름 순서로 내 파일·공유 파일·분류 없는 파일·보기가 막힌 파일이 번갈아 온다
            expected.add(labelled(ME, null, CONTRACT));
            fixtures.file(ME, null, "doc-" + System.nanoTime() + ".txt");
            expected.add(labelled(owner, folder, CONTRACT));
            fixtures.file(owner, folder, "doc-" + System.nanoTime() + ".txt");
            fixtures.shareWith(
                    owner, labelled(owner, folder, CONTRACT), ME, new Perm(false, false, false, false, false, false));
        }

        List<Long> found = new ArrayList<>();
        String[] cursor = {};
        boolean hasNext = true;
        for (int page = 0; hasNext; page++) {
            assertThat(page).as("끝나지 않음").isLessThanOrEqualTo(expected.size());
            JsonNode body = list(pageSize, concat(new String[] {"dt", "CONTRACT", "sb", sort, "so", "ASC"}, cursor));
            List<Long> seqs = seqs(body);
            hasNext = body.path("hasNext").asBoolean();
            int left = expected.size() - found.size();
            assertThat(seqs).hasSize(Math.min(left, pageSize)); // 거른 뒤의 쪽이 차 있다
            assertThat(hasNext).isEqualTo(seqs.size() == pageSize);
            found.addAll(seqs);
            cursor = new String[] {
                "cv", body.path("nextCursorValue").asString(""),
                "ci", body.path("nextCursor").asString(""),
                "ct", body.path("nextCursorType").asString("")
            };
        }

        assertThat(found).containsExactlyInAnyOrderElementsOf(expected);
        if (sort.equals("NAME")) {
            assertThat(found).containsExactlyElementsOf(expected);
        }
    }

    @Test
    void 감염된_파일과_검사_전_차단된_파일의_분류는_보이지_않는다() throws Exception {
        long infected = labelled(ME, null, CONTRACT);
        long clean = labelled(ME, null, CONTRACT);
        long unscanned = labelled(ME, null, CONTRACT);
        scanned(infected, "INFECTED");
        scanned(clean, "CLEAN");

        assertThat(search("dt", "CONTRACT")).containsExactlyInAnyOrder(clean, unscanned);
        assertThat(detailType(ME, infected)).isNull();

        systemConfig.upsertMalwareSettings(StowbaseFixtures.DEFAULT_TENANT, true, true, ME);
        assertThat(search("dt", "CONTRACT")).containsExactly(clean);
        assertThat(detailType(ME, unscanned)).isNull();
    }

    @Test
    void 문서_AI_를_끄면_필터는_결과_없음이고_다른_검색은_그대로다() throws Exception {
        long file = labelled(ME, null, CONTRACT);
        documentAi(false);

        assertThat(search("dt", "CONTRACT")).isEmpty();
        assertThat(search("sk", "doc-")).contains(file);
        assertThat(detailType(ME, file)).isNull();
    }

    // ---------------------------------------------------------------- helpers

    private void documentAi(boolean enabled) {
        systemConfig.upsertDocumentAiStatus(StowbaseFixtures.DEFAULT_TENANT, enabled, ME);
        tenantPolicy.evict(StowbaseFixtures.DEFAULT_TENANT);
    }

    private long labelled(int user, Long folder, DocumentLabels labels) {
        return labelled(user, folder, labels, ChatModelClassifier.VERSION);
    }

    private long labelled(int user, Long folder, DocumentLabels labels, String version) {
        long file = fixtures.file(user, folder, "doc-" + System.nanoTime() + ".txt");
        String key = "label-" + file;
        jdbc.update(
                "UPDATE tb_resource SET resource_save_name = ? WHERE user_seq = ? AND resource_seq = ?",
                key,
                user,
                file);
        jdbc.update(
                "INSERT INTO tb_document_index (user_seq, resource_seq, version_number, content_key, status, text_length, chunk_count, truncated, attempt, update_date) "
                        + "VALUES (?, ?, 1, ?, 'INDEXED', 1, 1, false, 1, CURRENT_TIMESTAMP)",
                user,
                file,
                key);
        assertThat(labelRepository.save(user, file, key, 1, labels, version)).isTrue();
        return file;
    }

    private void scanned(long file, String status) {
        jdbc.update(
                "INSERT INTO tb_malware_scan (storage_key, user_seq, resource_seq, status, scanned_date) VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP)",
                "label-" + file,
                ME,
                file,
                status);
    }

    private List<Long> search(String... params) throws Exception {
        return seqs(list(50, params));
    }

    private static List<Long> seqs(JsonNode body) {
        List<Long> seqs = new ArrayList<>();
        body.path("data").forEach(row -> seqs.add(row.path("resourceSeq").asLong()));
        return seqs;
    }

    private static String[] concat(String[] a, String[] b) {
        return Stream.of(a, b).flatMap(Stream::of).toArray(String[]::new);
    }

    private JsonNode list(int pageSize, String... params) throws Exception {
        var request = MockMvcRequestBuilders.get("/api/v1/resources")
                .param("st", "ALL")
                .param("ps", String.valueOf(pageSize));
        for (int i = 0; i < params.length; i += 2) {
            request.param(params[i], params[i + 1]);
        }
        String body = mockMvcPerform(withHost(request))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonMapper.shared().readTree(body);
    }

    /** @return 상세의 문서 종류. 분류가 없으면 null */
    private String detailType(int user, long file) throws Exception {
        String body = mockMvcPerform(withHost(MockMvcRequestBuilders.get("/api/v1/resources/{seq}", file)
                        .param("ss", String.valueOf(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.resourceSeq").value(file))
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonMapper.shared()
                .readTree(body)
                .path("data")
                .path("labels")
                .path("type")
                .asString(null);
    }
}

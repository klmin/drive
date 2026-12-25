package com.stowbase.content.docai.index;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.stowbase.content.docai.config.DocumentAiProperty;
import java.time.Duration;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

/** 본문 검색의 추가 탐색(흩어진 낱말) 분기 — 실제 질의 결과는 DocumentAiPipelineIntegrationTest 가 본다 */
class OpenSearchMatchFilesTest {

    private static final String SEARCH = "http://search/docs/_search";
    private static final String ONE_HIT = """
            {"hits":{"hits":[{"_source":{"drive_user_seq":1,"resource_seq":7},"highlight":{"content":["<em>a</em>"]}}]}}""";
    private static final String NO_HIT = """
            {"hits":{"hits":[]}}""";
    private static final SearchScope SCOPE = new SearchScope(1, 1, Set.of());

    private final RestClient.Builder builder = RestClient.builder().baseUrl("http://search");
    private final MockRestServiceServer server =
            MockRestServiceServer.bindTo(builder).build();
    private final OpenSearchIndex index = new OpenSearchIndex(
            builder.build(),
            JsonMapper.builder().build(),
            new DocumentAiProperty.Index(
                    "http://search",
                    null,
                    null,
                    "docs",
                    "docs-v1",
                    1,
                    0,
                    "cjk",
                    Duration.ofSeconds(1),
                    Duration.ofSeconds(1),
                    false),
            64);

    @Test
    void 추가_탐색이_실패해도_이미_찾은_파일은_준다() {
        server.expect(requestTo(SEARCH)).andRespond(withSuccess(ONE_HIT, MediaType.APPLICATION_JSON));
        server.expect(requestTo(SEARCH)).andRespond(withServerError());

        assertThat(index.matchFiles("a b", SCOPE, 10))
                .extracting(FileMatch::resourceSeq)
                .containsExactly(7L);
        server.verify();
    }

    @Test
    void 첫_검색의_실패는_그대로_알린다() {
        server.expect(requestTo(SEARCH)).andRespond(withServerError());

        assertThatThrownBy(() -> index.matchFiles("a b", SCOPE, 10)).isInstanceOf(HttpServerErrorException.class);
    }

    @Test
    void 색인이_아직_없으면_빈_결과다() {
        server.expect(requestTo(SEARCH)).andRespond(withStatus(HttpStatus.NOT_FOUND));
        server.expect(requestTo(SEARCH)).andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThat(index.matchFiles("a b", SCOPE, 10)).isEmpty();
        server.verify();
    }

    @Test
    void 낱말이_열_개일_때까지만_흩어진_낱말을_찾는다() {
        server.expect(requestTo(SEARCH)).andRespond(withSuccess(NO_HIT, MediaType.APPLICATION_JSON));
        server.expect(requestTo(SEARCH)).andRespond(withSuccess(NO_HIT, MediaType.APPLICATION_JSON)); // 낱말별 개수
        index.matchFiles(words(10), SCOPE, 10);
        server.verify();

        server.reset();
        server.expect(requestTo(SEARCH)).andRespond(withSuccess(NO_HIT, MediaType.APPLICATION_JSON));
        index.matchFiles(words(11), SCOPE, 10); // 한 번 더 부르면 예상 밖 요청으로 실패한다
        server.verify();
    }

    private static String words(int count) {
        return IntStream.range(0, count).mapToObj(i -> "word" + i).collect(Collectors.joining(" "));
    }
}

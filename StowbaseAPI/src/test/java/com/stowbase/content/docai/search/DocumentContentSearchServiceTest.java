package com.stowbase.content.docai.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.stowbase.content.docai.config.DocumentAiProperty;
import com.stowbase.content.docai.index.FileMatch;
import com.stowbase.content.docai.index.SearchIndex;
import com.stowbase.content.docai.qa.DocumentAccessGuard;
import com.stowbase.content.docai.repository.DocumentRepository;
import com.stowbase.content.docai.tenant.DocumentAiTenantPolicy;
import com.stowbase.drive.partition.PartitionKey;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;

class DocumentContentSearchServiceTest {

    private final DocumentRepository repository = mock(DocumentRepository.class);
    private final SearchIndex index = mock(SearchIndex.class);
    private final DocumentAiTenantPolicy tenantPolicy = mock(DocumentAiTenantPolicy.class);

    private final DocumentAccessGuard accessGuard = mock(DocumentAccessGuard.class);

    @BeforeEach
    void setUp() {
        when(accessGuard.viewable(anyInt(), any()))
                .thenAnswer(i -> Set.copyOf(i.<Collection<PartitionKey>>getArgument(1)));
        when(repository.findTenantSeq(10)).thenReturn(1);
        when(repository.findSharedRoots(10)).thenReturn(Set.of());
        when(tenantPolicy.isEnabled(1)).thenReturn(true);
    }

    @Test
    void 점수_순서대로_파일과_하이라이트를_준다() {
        when(index.matchFiles(eq("보고서"), any(), eq(50)))
                .thenReturn(List.of(new FileMatch(10, 2, "<em>보고서</em>"), new FileMatch(10, 1, null)));

        var result = service(true).search(10, " 보고서 ");

        assertThat(result.keySet()).containsExactly(2L, 1L);
        assertThat(result.get(2L)).isEqualTo("<em>보고서</em>");
        assertThat(result.get(1L)).isNull();
    }

    @Test
    void 볼_수_없는_파일은_본문이_맞아도_뺀다() {
        when(index.matchFiles(any(), any(), anyInt()))
                .thenReturn(List.of(new FileMatch(20, 1, "막힌 본문"), new FileMatch(20, 2, "열린 본문")));
        doReturn(Set.of(new PartitionKey(20, 2))).when(accessGuard).viewable(eq(10), any());

        assertThat(service(true).search(10, "본문")).containsOnlyKeys(2L);
    }

    @Test
    void 꺼져_있거나_검색어가_없으면_색인을_부르지_않는다() {
        assertThat(service(false).search(10, "보고서")).isEmpty();
        assertThat(service(true).search(10, " ")).isEmpty();
        when(tenantPolicy.isEnabled(1)).thenReturn(false);
        assertThat(service(true).search(10, "보고서")).isEmpty();
        verifyNoInteractions(index);
    }

    @Test
    void 색인이_죽어도_이름_검색으로_내려간다() {
        when(index.matchFiles(any(), any(), anyInt())).thenThrow(new ResourceAccessException("connection refused"));

        assertThat(service(true).search(10, "보고서")).isEmpty();
    }

    private DocumentContentSearchService service(boolean enabled) {
        return new DocumentContentSearchService(
                repository, index, accessGuard, tenantPolicy, new DocumentAiProperty.Search(enabled, 50));
    }
}

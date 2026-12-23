package com.thinkfree.drive.docai.label;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.thinkfree.drive.docai.config.DocumentAiProperty;
import com.thinkfree.drive.docai.tenant.DocumentAiTenantPolicy;
import com.thinkfree.drive.global.security.TenantContext;
import com.thinkfree.drive.malware.guard.MalwarePolicy;
import com.thinkfree.drive.partition.PartitionKey;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class DocumentLabelLookupTest {

    private final DocumentAiProperty property = mock();
    private final DocumentAiTenantPolicy tenantPolicy = mock();
    private final DocumentLabelRepository repository = mock();
    private final DocumentLabelLookup lookup =
            new DocumentLabelLookup(property, tenantPolicy, mock(MalwarePolicy.class), repository);

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    @Test
    void LLM_제공자가_없는_서버에서는_테넌트가_켜도_분류를_쓰지_않는다() {
        when(tenantPolicy.isEnabled(1)).thenReturn(true);
        TenantContext.set(1);
        provider("none");

        assertThat(lookup.current(new PartitionKey(7, 11L))).isEmpty();
        assertThat(lookup.filter(DocumentType.CONTRACT, Set.of())).isEmpty();
        verifyNoInteractions(repository);

        provider("openai");
        assertThat(lookup.filter(DocumentType.CONTRACT, Set.of()))
                .contains(new DocumentLabelFilter(new DocumentLabelScope(1, false), DocumentType.CONTRACT, Set.of()));
    }

    private void provider(String name) {
        when(property.embedding()).thenReturn(new DocumentAiProperty.Embedding(name, "m", 8, 1));
    }
}

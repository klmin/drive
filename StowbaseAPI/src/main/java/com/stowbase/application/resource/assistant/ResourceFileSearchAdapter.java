package com.thinkfree.drive.application.resource.assistant;

import com.thinkfree.drive.application.resource.ResourceUseCase;
import com.thinkfree.drive.application.resource.command.ResourceSearchCommand;
import com.thinkfree.drive.application.resource.info.ResourceListInfo;
import com.thinkfree.drive.docai.assistant.search.FileHit;
import com.thinkfree.drive.docai.assistant.search.FileSearchCriteria;
import com.thinkfree.drive.docai.assistant.search.FileSearchPort;
import com.thinkfree.drive.partition.PartitionKey;
import com.thinkfree.drive.resource.enums.ResourceSearchType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * AI 어시스턴트 찾기 = 검색창의 전체 검색 그대로(ai-assistant-nl-search.md §3). 권한·휴지통 제외·공유 받은 파일·정렬·본문 매치가 같다.
 * 조건을 command 로 옮길 뿐 어시스턴트 전용 쿼리를 두지 않는다.
 */
@Component
@RequiredArgsConstructor
public class ResourceFileSearchAdapter implements FileSearchPort {

    private final ResourceUseCase resourceUseCase;

    @Override
    public List<FileHit> search(int requestUserSeq, FileSearchCriteria criteria, Collection<PartitionKey> within, int size) {
        var command = ResourceSearchCommand.builder()
                                           .searchType(ResourceSearchType.ALL)
                                           .searchKeyword(criteria.keyword())
                                           .resourceType(criteria.resourceType())
                                           .fileType(criteria.fileType())
                                           .ownerIds(criteria.owners().stream().map(FileSearchCriteria.Owner::userId).toList())
                                           .startDate(criteria.from())
                                           .endDate(criteria.to())
                                           .sortBy(criteria.sortBy())
                                           .sortOrder(criteria.sortOrder())
                                           .within(Set.copyOf(within))
                                           .pageSize(size)
                                           .build();
        return resourceUseCase.search(command, requestUserSeq).list().stream().map(ResourceFileSearchAdapter::hit).toList();
    }

    private static FileHit hit(ResourceListInfo info) {
        return new FileHit(info.userSeq(), info.resourceSeq(), info.resourceName(), info.resourceType(), info.ext(), info.ownerName(), info.sizeByte(),
                           info.resourceUpdateDate() != null ? info.resourceUpdateDate() : info.resourceRegisterDate(), info.contentHighlight());
    }
}

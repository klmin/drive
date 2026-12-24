package com.stowbase.content.cleanup;

import com.stowbase.content.docai.assistant.AssistantConversationRepository;
import com.stowbase.identity.user.cleanup.UserDataCleaner;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class ContentUserDataCleaner implements UserDataCleaner {

    private final AssistantConversationRepository assistantConversationRepository;

    @Override
    public void deleteByUsers(List<Integer> userSeqList) {
        // AI 어시스턴트 대화 — 답변에 문서 내용이 담겨 있다(턴은 FK CASCADE)
        assistantConversationRepository.deleteByUsers(userSeqList);
    }
}

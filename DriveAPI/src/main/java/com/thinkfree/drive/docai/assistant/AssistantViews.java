package com.thinkfree.drive.docai.assistant;

import com.thinkfree.drive.docai.qa.QaSource;
import com.thinkfree.drive.partition.PartitionKey;

import java.util.List;
import java.util.Set;

/** 화면에 내보내는 모양 — 저장된 범위·출처에 지금 권한(available)을 붙인다 */
public final class AssistantViews {

    private AssistantViews() {
    }

    /** @param available false 면 지금 볼 수 없다(공유 해제·삭제) */
    public record ScopeView(ScopeItem item, boolean available) {
    }

    /** @param available false 면 지금 볼 수 없다 — 이름·앞부분을 감춘다 */
    public record SourceView(int no, int ss, long resourceSeq, String name, Integer pageNo, String snippet, boolean available) {

        static SourceView of(QaSource source, Set<PartitionKey> viewable) {
            boolean available = viewable.contains(new PartitionKey(source.driveUserSeq(), source.resourceSeq()));
            return available
                    ? new SourceView(source.no(), source.driveUserSeq(), source.resourceSeq(), source.name(), source.pageNo(), source.snippet(), true)
                    : new SourceView(source.no(), source.driveUserSeq(), source.resourceSeq(), null, null, null, false);
        }
    }

    public record TurnView(Turn turn, List<SourceView> sources) {

        static TurnView of(Turn turn, Set<PartitionKey> viewable) {
            return new TurnView(turn, turn.sources().stream().map(s -> SourceView.of(s, viewable)).toList());
        }

        /** 방금 만든 턴 — 출처는 답변 직전에 권한을 확인했다 */
        static TurnView fresh(Turn turn) {
            return new TurnView(turn, turn.sources().stream()
                                          .map(s -> new SourceView(s.no(), s.driveUserSeq(), s.resourceSeq(), s.name(), s.pageNo(), s.snippet(), true))
                                          .toList());
        }
    }

    public record ConversationDetail(Conversation conversation, List<ScopeView> scope, List<TurnView> turns) {
    }

    /** 대화 만들기 결과 — 범위는 방금 확인했다 */
    public record Started(Conversation conversation, List<ScopeView> scope, TurnView turn) {
    }
}

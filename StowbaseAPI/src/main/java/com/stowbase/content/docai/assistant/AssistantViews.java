package com.stowbase.content.docai.assistant;

import com.stowbase.content.docai.assistant.search.FileHit;
import com.stowbase.content.docai.qa.QaSource;
import com.stowbase.drive.partition.PartitionKey;
import java.util.List;
import java.util.Set;

/** 화면에 내보내는 모양 — 저장된 범위·출처에 지금 권한(available)을 붙인다 */
public final class AssistantViews {

    private AssistantViews() {}

    /** @param available false 면 지금 볼 수 없다(공유 해제·삭제) */
    public record ScopeView(ScopeItem item, boolean available) {}

    /** @param available false 면 지금 볼 수 없다 — 이름·앞부분을 감춘다 */
    public record SourceView(
            int no, int ss, long resourceSeq, String name, Integer pageNo, String snippet, boolean available) {

        static SourceView of(QaSource source, Set<PartitionKey> viewable) {
            boolean available = viewable.contains(new PartitionKey(source.driveUserSeq(), source.resourceSeq()));
            return available
                    ? new SourceView(
                            source.no(),
                            source.driveUserSeq(),
                            source.resourceSeq(),
                            source.name(),
                            source.pageNo(),
                            source.snippet(),
                            true)
                    : new SourceView(source.no(), source.driveUserSeq(), source.resourceSeq(), null, null, null, false);
        }
    }

    /** @param available false 면 지금 볼 수 없다 — 이름·소유자·본문 하이라이트를 감춘다 */
    public record FileView(FileHit hit, boolean available) {

        static FileView of(FileHit hit, Set<PartitionKey> viewable) {
            return viewable.contains(key(hit))
                    ? new FileView(hit, true)
                    : new FileView(
                            new FileHit(
                                    hit.ss(),
                                    hit.resourceSeq(),
                                    null,
                                    hit.resourceType(),
                                    null,
                                    null,
                                    null,
                                    null,
                                    null),
                            false);
        }

        static PartitionKey key(FileHit hit) {
            return new PartitionKey(hit.ss(), hit.resourceSeq());
        }
    }

    public record TurnView(Turn turn, List<SourceView> sources, List<FileView> files) {

        static TurnView of(Turn turn, Set<PartitionKey> viewable) {
            return new TurnView(
                    turn,
                    turn.sources().stream().map(s -> SourceView.of(s, viewable)).toList(),
                    turn.files().stream().map(f -> FileView.of(f, viewable)).toList());
        }

        /** 방금 만든 턴 — 출처·파일은 바로 앞에서 권한을 확인했다 */
        static TurnView fresh(Turn turn) {
            return new TurnView(
                    turn,
                    turn.sources().stream()
                            .map(s -> new SourceView(
                                    s.no(), s.driveUserSeq(), s.resourceSeq(), s.name(), s.pageNo(), s.snippet(), true))
                            .toList(),
                    turn.files().stream().map(f -> new FileView(f, true)).toList());
        }
    }

    public record ConversationDetail(Conversation conversation, List<ScopeView> scope, List<TurnView> turns) {}

    /** 대화 만들기 결과 — 범위는 방금 확인했다 */
    public record Started(Conversation conversation, List<ScopeView> scope, TurnView turn) {}
}

package com.thinkfree.drive.common;

import org.testcontainers.kafka.KafkaContainer;

/**
 * 테스트용 Kafka 컨테이너.
 *
 * <p>{@link KafkaContainer} 는 컨테이너를 띄운 뒤 시작 스크립트를 복사하고, 컨테이너는 파일이 보이면 바로 실행한다. 복사가 덜 끝났으면
 * {@code Text file busy}(종료 코드 126)로 죽으므로, 126 인 동안만 다시 실행한다. 다른 종료 코드는 그대로 낸다.
 *
 * @see <a href="https://github.com/testcontainers/testcontainers-java/issues/11682">testcontainers-java#11682 — 고쳐지면 {@link #COMMAND} 를 지운다</a>
 */
public final class TestKafkaContainer {

    private static final String IMAGE = System.getProperty("drive.test.kafka.image", "apache/kafka:4.1.1");

    /** 경로는 KafkaContainer 가 시작 스크립트를 복사하는 곳(비공개 상수라 따로 적는다) */
    private static final String COMMAND = """
            script=/tmp/testcontainers_start.sh
            until [ -f $script ]; do sleep 0.1; done
            while $script; code=$?; [ $code -eq 126 ]; do sleep 0.1; done
            exit $code
            """;

    private TestKafkaContainer() {}

    public static KafkaContainer create() {
        return new KafkaContainer(IMAGE).withCommand("sh", "-c", COMMAND);
    }
}

package com.stowbase.content.render;

/**
 * @param morePages 읽은 쪽 뒤에 쪽이 더 있다
 * @param skipped   쪽 안의 그림을 빼고 그렸으면 그 이유. 다 그렸으면 null
 */
record DecodedSource(boolean morePages, String skipped) {

    /** 프로세스 사이에 파일로 넘긴다 */
    static DecodedSource parse(String text) {
        String[] fields = text.split(" ", 2);
        return new DecodedSource(Boolean.parseBoolean(fields[0]), fields.length == 1 ? null : fields[1]);
    }

    String format() {
        return skipped == null ? String.valueOf(morePages) : morePages + " " + skipped;
    }
}

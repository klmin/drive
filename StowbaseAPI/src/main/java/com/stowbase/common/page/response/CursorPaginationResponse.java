package com.stowbase.common.page.response;

import com.stowbase.common.page.CursorApiPage;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class CursorPaginationResponse<T> {
    private List<T> list;
    private CursorApiPage<?> page;

    public static <T> CursorPaginationResponse<T> of(List<T> list, CursorApiPage<?> page) {
        return CursorPaginationResponse.<T>builder().list(list).page(page).build();
    }
}

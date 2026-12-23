package com.stowbase.api.page.response;

import com.stowbase.api.page.ApiPage;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class PaginationResponse<T> {
    private List<T> list;
    private ApiPage page;

    public static <T> PaginationResponse<T> of(List<T> list, ApiPage page) {
        return PaginationResponse.<T>builder().list(list).page(page).build();
    }
}

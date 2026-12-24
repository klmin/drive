package com.stowbase.identity.adapter.in.web.admin.response;

import com.stowbase.common.response.ByteDownloadResponse;

public sealed interface AdminImportCsvResponse permits AdminImportCsvResponse.Success, AdminImportCsvResponse.Fail {

    record Success(int insertCount) implements AdminImportCsvResponse {}

    record Fail(ByteDownloadResponse response) implements AdminImportCsvResponse {}
}

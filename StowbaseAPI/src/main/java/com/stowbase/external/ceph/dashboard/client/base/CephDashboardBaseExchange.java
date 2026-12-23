package com.stowbase.external.ceph.dashboard.client.base;

import com.stowbase.constants.StowbaseConstants;
import org.springframework.http.MediaType;
import org.springframework.web.service.annotation.HttpExchange;

@HttpExchange(
        url = "/api",
        accept = StowbaseConstants.CEPH_API_MEDIA_TYPE,
        contentType = MediaType.APPLICATION_JSON_VALUE)
public interface CephDashboardBaseExchange {}

package com.stowbase.platform.adapter.in.web.admin.systemconfig.response;

import java.util.List;

public record AccessRestrictionResponse(boolean enabled, List<String> allowedCountries, List<String> allowedIps) {}

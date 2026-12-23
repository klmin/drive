package com.stowbase.external.ceph.dashboard.request;

public record CephAuthRequest
(
    String username,
    String password
)
{
}

package com.stowbase.identity.sso.model;

/**
 * @param emailVerified IdP 가 준 {@code email_verified} — 클레임이 없으면 null
 */
public record SsoUserInfo(String subject, String email, String name, Boolean emailVerified) {}

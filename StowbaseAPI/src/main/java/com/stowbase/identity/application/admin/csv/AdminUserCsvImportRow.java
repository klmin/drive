package com.stowbase.identity.application.admin.csv;

import com.stowbase.common.csv.annotation.CsvField;
import com.stowbase.common.csv.annotation.CsvHeader;
import com.stowbase.common.csv.annotation.CsvModel;
import com.stowbase.common.csv.annotation.CsvRequiredTogether;
import com.stowbase.common.csv.validation.normalizer.CountryCodeNormalizer;
import com.stowbase.common.csv.validation.normalizer.PhoneNumberNormalizer;
import com.stowbase.identity.application.admin.csv.constraint.CountryCodeConstraint;
import com.stowbase.identity.application.admin.csv.constraint.EmailConstraint;
import com.stowbase.identity.application.admin.csv.constraint.PasswordConstraint;
import com.stowbase.identity.user.entity.User;
import lombok.Getter;

@CsvModel
@CsvRequiredTogether(fields = {"countryCode", "phoneNumber"})
@Getter
public class AdminUserCsvImportRow {
    @CsvHeader(key = "UserID", index = 0)
    @CsvField(max = 254, unique = true, constraints = EmailConstraint.class)
    private String userId;

    @CsvHeader(key = "Password", index = 1)
    @CsvField(min = 8, max = 64, constraints = PasswordConstraint.class)
    private String pw;

    @CsvHeader(key = "Name", index = 2)
    @CsvField(max = User.USER_NAME_MAX_LENGTH)
    private String userName;

    @CsvHeader(key = "StorageLimit(GB)", index = 3)
    @CsvField(max = 10)
    private Integer totalQuotaByte;

    @CsvHeader(key = "CountryCode", index = 4)
    @CsvField(
            max = 3,
            required = false,
            normalizers = CountryCodeNormalizer.class,
            constraints = CountryCodeConstraint.class)
    private String countryCode;

    @CsvHeader(key = "PhoneNumber", index = 5)
    @CsvField(max = 20, required = false, normalizers = PhoneNumberNormalizer.class)
    private String phoneNumber;
}

package com.stowbase.content.pii.detect;

import com.stowbase.drive.resource.insight.PiiType;
import java.util.regex.Matcher;

final class EmailPattern extends RegexPiiPattern {

    EmailPattern() {
        super(
                PiiType.EMAIL,
                "(?<![A-Za-z0-9._%+-])[A-Za-z0-9._%+-]{1,64}@[A-Za-z0-9-]{1,63}(?:\\.[A-Za-z0-9-]{1,63})*\\.[A-Za-z]{2,24}");
    }

    @Override
    boolean accept(Matcher m, CharSequence text) {
        return true;
    }
}

package com.stowbase.util.file;

public record FileNameParts
(
    String baseFileName,
    int copyNumber,
    boolean copyFile
)
{
}

package org.mediasync;

public enum LogLevel 
{
    DEBUG(0, "DBG"),
    INFO(1, "INF"),
    WARN(2, "WRN"),
    ERROR(3, "ERR"),
    FATAL(4, "FAT"),
    SUCCESS(5, "SCS"),
    ALERT(6, "ALR"),
    CRITICAL(7, "CRT");

    public final int value;
    public final String tag;

    LogLevel(int value, String tag)
    {
        this.value = value;
        this.tag = tag;
    }
}
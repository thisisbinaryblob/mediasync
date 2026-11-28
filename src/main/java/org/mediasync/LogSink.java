package org.mediasync;

@FunctionalInterface
public interface LogSink extends AutoCloseable
{
    void write(LogLevel level, String component, String message);

    @Override
    default void close() throws Exception {}
}
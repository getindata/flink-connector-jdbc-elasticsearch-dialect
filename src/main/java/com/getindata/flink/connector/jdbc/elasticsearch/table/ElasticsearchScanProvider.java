package com.getindata.flink.connector.jdbc.elasticsearch.table;

import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.apache.flink.api.common.eventtime.WatermarkStrategy;
import org.apache.flink.connector.jdbc.core.datastream.source.JdbcSource;
import org.apache.flink.streaming.api.datastream.DataStream;
import org.apache.flink.streaming.api.environment.StreamExecutionEnvironment;
import org.apache.flink.streaming.api.transformations.SourceTransformation;
import org.apache.flink.table.connector.ProviderContext;
import org.apache.flink.table.connector.source.DataStreamScanProvider;
import org.apache.flink.table.data.RowData;

import java.util.Optional;

@RequiredArgsConstructor
class ElasticsearchScanProvider implements DataStreamScanProvider {

    @NonNull
    private final DataStreamScanProvider delegate;

    @Override
    @SuppressWarnings("unchecked")
    public DataStream<RowData> produceDataStream(ProviderContext context, StreamExecutionEnvironment env) {
        // JdbcSource is only reachable through the stream, as its provider is private in the parent
        var jdbcStream = (SourceTransformation<RowData, ?, ?>)
                delegate.produceDataStream(context, env).getTransformation();
        var source = new ElasticsearchJdbcSource<>((JdbcSource<RowData>) jdbcStream.getSource());
        var stream = env.fromSource(source, WatermarkStrategy.noWatermarks(), jdbcStream.getName());
        Optional.ofNullable(jdbcStream.getUid()).ifPresent(stream::uid);
        return stream;
    }

    @Override
    public boolean isBounded() {
        return delegate.isBounded();
    }
}

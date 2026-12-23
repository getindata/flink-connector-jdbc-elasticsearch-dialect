package com.getindata.flink.connector.jdbc.elasticsearch.table;

import org.apache.flink.connector.jdbc.core.datastream.source.enumerator.JdbcSourceEnumStateSerializer;
import org.apache.flink.connector.jdbc.core.datastream.source.enumerator.JdbcSourceEnumeratorState;
import org.apache.flink.connector.jdbc.core.datastream.source.split.CheckpointedOffset;
import org.apache.flink.connector.jdbc.core.datastream.source.split.JdbcSourceSplit;
import org.apache.flink.connector.jdbc.core.datastream.source.split.JdbcSourceSplitSerializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.Serializable;
import java.io.UTFDataFormatException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LongSqlSplitSerializerTest {

    private static final int MAX_WRITE_UTF_BYTES = 65535;
    private static final String SHORT_SQL = "SELECT \"a\" FROM \"idx\" WHERE \"id\" BETWEEN ? AND ?";
    private static final String LONG_SQL = "x".repeat(72501);

    private final JdbcSourceSplitSerializer upstream = new JdbcSourceSplitSerializer();
    private final LongSqlSplitSerializer serializer = new LongSqlSplitSerializer();

    @Test
    void shouldKeepUpstreamFormatForShortSql() throws IOException {
        var split = split("1", SHORT_SQL);
        var upstreamBytes = upstream.serialize(split);

        assertThat(serializer.serialize(split)).isEqualTo(upstreamBytes);
        assertThat(serializer.deserialize(upstream.getVersion(), upstreamBytes)).isEqualTo(split);
    }

    @Test
    void shouldSerializeSqlTooLongForUpstream() throws IOException {
        var split = split("1", LONG_SQL);

        assertThatThrownBy(() -> upstream.serialize(split)).hasRootCauseInstanceOf(UTFDataFormatException.class);
        assertThat(roundTrip(split)).isEqualTo(split);
    }

    @Test
    void shouldSerializeLongSqlWithoutParametersAndOffset() throws IOException {
        var split = new JdbcSourceSplit("1", LONG_SQL, null, null);

        assertThat(roundTrip(split)).isEqualTo(split);
    }

    @ParameterizedTest
    @ValueSource(strings = {"a", "\0", "ą", "€", "😀"})
    void shouldUseUpstreamFormatExactlyUpToItsLimit(String character) throws IOException {
        var bytesPerCharacter = switch (character) {
            case "a" -> 1;
            case "\0", "ą" -> 2;
            case "€" -> 3;
            default -> 6;
        };
        var repeated = character.repeat(MAX_WRITE_UTF_BYTES / bytesPerCharacter);
        var atLimit = split("1", repeated + "a".repeat(MAX_WRITE_UTF_BYTES % bytesPerCharacter));
        var aboveLimit = split("1", atLimit.getSqlTemplate() + "a");

        assertThat(serializer.serialize(atLimit)).isEqualTo(upstream.serialize(atLimit));
        assertThat(roundTrip(atLimit)).isEqualTo(atLimit);
        assertThatThrownBy(() -> upstream.serialize(aboveLimit)).hasRootCauseInstanceOf(UTFDataFormatException.class);
        assertThat(roundTrip(aboveLimit)).isEqualTo(aboveLimit);
    }

    @Test
    void shouldSerializeEnumeratorStateWithLongAndShortSql() throws IOException {
        var stateSerializer = new JdbcSourceEnumStateSerializer(serializer);
        var state = new JdbcSourceEnumeratorState(
                List.of(split("1", LONG_SQL), split("2", SHORT_SQL)),
                List.of(split("3", SHORT_SQL), split("4", LONG_SQL)),
                List.of(split("5", LONG_SQL), split("6", LONG_SQL)),
                "user state");

        assertThat(stateSerializer.deserialize(stateSerializer.getVersion(), stateSerializer.serialize(state)))
                .isEqualTo(state);
    }

    private JdbcSourceSplit roundTrip(JdbcSourceSplit split) throws IOException {
        return serializer.deserialize(serializer.getVersion(), serializer.serialize(split));
    }

    private static JdbcSourceSplit split(String id, String sql) {
        return new JdbcSourceSplit(id, sql, new Serializable[] {0L, 100L, "Product X"}, new CheckpointedOffset(7, 3));
    }
}

package com.getindata.flink.connector.jdbc.elasticsearch.table;

import org.apache.flink.connector.jdbc.core.datastream.source.split.JdbcSourceSplit;
import org.apache.flink.connector.jdbc.core.datastream.source.split.JdbcSourceSplitSerializer;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.Serializable;
import java.nio.charset.StandardCharsets;

/**
 * Supports SQL longer than the 65535 bytes. Shorter SQL is written in the parent's format.
 */
class LongSqlSplitSerializer extends JdbcSourceSplitSerializer {

    private static final int MAX_WRITE_UTF_BYTES = 65535;
    private static final String APPENDED_SQL_MARKER = "";

    @Override
    public void serializeJdbcSourceSplit(DataOutputStream out, JdbcSourceSplit split) throws IOException {
        if (writeUtfLength(split.getSqlTemplate()) <= MAX_WRITE_UTF_BYTES) {
            super.serializeJdbcSourceSplit(out, split);
            return;
        }
        super.serializeJdbcSourceSplit(out, withSql(split, APPENDED_SQL_MARKER));
        var sql = split.getSqlTemplate().getBytes(StandardCharsets.UTF_8);
        out.writeInt(sql.length);
        out.write(sql);
    }

    @Override
    public JdbcSourceSplit deserializeJdbcSourceSplit(DataInputStream in) throws IOException, ClassNotFoundException {
        var split = super.deserializeJdbcSourceSplit(in);
        if (!APPENDED_SQL_MARKER.equals(split.getSqlTemplate())) {
            return split;
        }
        var sql = new byte[in.readInt()];
        in.readFully(sql);
        return withSql(split, new String(sql, StandardCharsets.UTF_8));
    }

    private static JdbcSourceSplit withSql(JdbcSourceSplit split, String sql) {
        return new JdbcSourceSplit(
                split.splitId(), sql, (Serializable[]) split.getParameters(), split.getCheckpointedOffset());
    }

    private static long writeUtfLength(String value) {
        return value.chars().mapToLong(LongSqlSplitSerializer::writeUtfLength).sum();
    }

    private static long writeUtfLength(int character) {
        if (character >= 0x0001 && character <= 0x007F) {
            return 1;
        }
        if (character <= 0x07FF) {
            return 2;
        }
        return 3;
    }
}

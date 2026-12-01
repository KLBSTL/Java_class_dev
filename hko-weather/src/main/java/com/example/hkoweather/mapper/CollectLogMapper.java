package com.example.hkoweather.mapper;

import com.example.hkoweather.domain.CollectLog;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface CollectLogMapper {

    /** 批次开始即落一行 RUNNING，便于异常中断也能看到记录。 */
    @Insert("""
            INSERT INTO collect_log (batch_no, trigger_type, started_at, status, total_files)
            VALUES (#{batchNo}, 'MANUAL', #{startedAt}, 'RUNNING', #{totalFiles})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertRunning(CollectLog log);

    /** 批次结束回填计数、耗时与错误摘要。 */
    @Update("""
            UPDATE collect_log
               SET finished_at    = #{finishedAt},
                   status         = #{status},
                   success_files  = #{successFiles},
                   fetched_rows   = #{fetchedRows},
                   inserted_rows  = #{insertedRows},
                   updated_rows   = #{updatedRows},
                   skipped_rows   = #{skippedRows},
                   failed_rows    = #{failedRows},
                   message        = #{message},
                   duration_ms    = #{durationMs}
             WHERE id = #{id}
            """)
    int finish(CollectLog log);
}

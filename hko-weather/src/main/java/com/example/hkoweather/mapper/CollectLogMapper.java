package com.example.hkoweather.mapper;

import com.example.hkoweather.domain.CollectLog;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface CollectLogMapper {

    @Insert("""
            INSERT INTO collect_log (batch_no, trigger_type, started_at, status, total_files)
            VALUES (#{batchNo}, 'MANUAL', #{startedAt}, 'RUNNING', #{totalFiles})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertRunning(CollectLog log);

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

    @Update("""
            UPDATE collect_log
               SET status = 'FAILED', finished_at = CONVERT_TZ(UTC_TIMESTAMP(), '+00:00', '+08:00'),
                   message = '采集进程中断，本批次未完成，可重新采集'
             WHERE status = 'RUNNING'
            """)
    int finishInterrupted();

    /** 日志分页：status 为空表示全部；按开始时间倒序，同秒用 id 兜底稳定排序。 */
    @Select("""
            <script>
            SELECT id, batch_no, trigger_type, started_at, finished_at, status, total_files,
                   success_files, fetched_rows, inserted_rows, updated_rows, skipped_rows,
                   failed_rows, message, duration_ms, created_at, updated_at
              FROM collect_log
            <where>
              <if test="status != null"> status = #{status} </if>
            </where>
             ORDER BY started_at DESC, id DESC
             LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<CollectLog> selectPage(@Param("status") String status,
                                @Param("limit") int limit,
                                @Param("offset") long offset);

    @Select("""
            <script>
            SELECT COUNT(*) FROM collect_log
            <where>
              <if test="status != null"> status = #{status} </if>
            </where>
            </script>
            """)
    long countLogs(@Param("status") String status);

    @Select("""
            SELECT id, batch_no, trigger_type, started_at, finished_at, status, total_files,
                   success_files, fetched_rows, inserted_rows, updated_rows, skipped_rows,
                   failed_rows, message, duration_ms, created_at, updated_at
              FROM collect_log
             WHERE batch_no = #{batchNo}
            """)
    CollectLog selectByBatchNo(@Param("batchNo") String batchNo);
}

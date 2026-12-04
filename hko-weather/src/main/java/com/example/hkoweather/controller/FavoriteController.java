package com.example.hkoweather.controller;

import com.example.hkoweather.common.ApiResponse;
import com.example.hkoweather.common.PageResult;
import com.example.hkoweather.dto.FavoriteCreateRequest;
import com.example.hkoweather.dto.FavoriteListItem;
import com.example.hkoweather.dto.FavoriteNoteRequest;
import com.example.hkoweather.service.FavoriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "收藏", description = "收藏分页、新增、修改备注、取消收藏")
@Validated
@RestController
@RequestMapping("/api/favorites")
public class FavoriteController {

    private final FavoriteService favoriteService;

    public FavoriteController(FavoriteService favoriteService) {
        this.favoriteService = favoriteService;
    }

    @Operation(summary = "收藏分页", description = "keyword 匹配日期前缀或备注；recordId 为可选过滤（详情页判断是否已收藏）")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", useReturnTypeSchema = true, description = "查询成功"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "参数非法",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @GetMapping
    public ApiResponse<PageResult<FavoriteListItem>> page(
            @Parameter(description = "页码，从 1 开始", example = "1")
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "page 最小为 1") int page,

            @Parameter(description = "每页条数 1~50", example = "10")
            @RequestParam(defaultValue = "10")
            @Min(value = 1, message = "size 最小为 1")
            @Max(value = 50, message = "size 最大为 50") int size,

            @Parameter(description = "关键词：日期前缀或备注片段", example = "2020-07")
            @RequestParam(required = false) @Size(max = 32, message = "keyword 最长 32 个字符")
            String keyword,

            @Parameter(description = "可选：只查某条天气记录的收藏", example = "1")
            @RequestParam(required = false) @Positive(message = "recordId 必须为正整数")
            Long recordId) {
        return ApiResponse.ok(favoriteService.page(page, size, keyword, recordId));
    }

    @Operation(summary = "新增收藏", description = "重复收藏返回 409；记录不存在返回 404")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", useReturnTypeSchema = true, description = "新增成功"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "参数校验失败",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "天气记录不存在",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "已收藏",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @PostMapping
    public ApiResponse<FavoriteListItem> create(@Valid @RequestBody FavoriteCreateRequest request) {
        return ApiResponse.ok(favoriteService.create(request.recordId(), request.note()));
    }

    @Operation(summary = "修改备注", description = "note 传空字符串表示清除备注")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", useReturnTypeSchema = true, description = "修改成功"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "参数非法",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "收藏不存在",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @PutMapping("/{id}")
    public ApiResponse<FavoriteListItem> updateNote(
            @Parameter(description = "收藏主键", example = "1", required = true)
            @PathVariable @Positive(message = "id 必须为正整数") long id,
            @Valid @RequestBody FavoriteNoteRequest request) {
        return ApiResponse.ok(favoriteService.updateNote(id, request.note()));
    }

    @Operation(summary = "取消收藏", description = "删除成功返回 code=0；不存在返回 404")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", useReturnTypeSchema = true, description = "删除成功"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "参数非法",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "收藏不存在",
                    content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(
            @Parameter(description = "收藏主键", example = "1", required = true)
            @PathVariable @Positive(message = "id 必须为正整数") long id) {
        favoriteService.delete(id);
        return ApiResponse.ok("已取消收藏", null);
    }
}

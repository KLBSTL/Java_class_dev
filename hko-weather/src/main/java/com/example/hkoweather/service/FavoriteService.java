package com.example.hkoweather.service;

import com.example.hkoweather.common.ApiException;
import com.example.hkoweather.common.PageResult;
import com.example.hkoweather.domain.Favorite;
import com.example.hkoweather.dto.FavoriteListItem;
import com.example.hkoweather.mapper.FavoriteMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class FavoriteService {

    private final FavoriteMapper favoriteMapper;

    public FavoriteService(FavoriteMapper favoriteMapper) {
        this.favoriteMapper = favoriteMapper;
    }

    @Transactional(readOnly = true)
    public PageResult<FavoriteListItem> page(int page, int size, String keyword, Long recordId) {
        String normalizedKeyword = normalizeText(keyword);
        if (normalizedKeyword != null) {
            normalizedKeyword = normalizedKeyword.replace("!", "!!").replace("%", "!%").replace("_", "!_");
        }
        long total = favoriteMapper.count(normalizedKeyword, recordId);
        long offset = (long) (page - 1) * size;
        List<FavoriteListItem> list = offset >= total
                ? List.of()
                : favoriteMapper.selectPage(normalizedKeyword, recordId, offset, size);
        return PageResult.of(list, total, page, size);
    }

    @Transactional(rollbackFor = Exception.class)
    public FavoriteListItem create(long recordId, String note) {
        Favorite entity = new Favorite();
        entity.setRecordId(recordId);
        entity.setNote(normalizeText(note));
        try {
            if (favoriteMapper.insert(entity) == 0) {
                throw new ApiException(HttpStatus.NOT_FOUND, "天气记录不存在：" + recordId);
            }
        } catch (DuplicateKeyException ex) {
            throw new ApiException(HttpStatus.CONFLICT, "该记录已收藏，可直接修改备注");
        }
        return favoriteMapper.selectItemById(entity.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public FavoriteListItem updateNote(long id, String note) {
        favoriteMapper.updateNote(id, normalizeText(note));
        FavoriteListItem saved = favoriteMapper.selectItemById(id);
        if (saved == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "收藏不存在：" + id);
        }
        return saved;
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(long id) {
        if (favoriteMapper.deleteById(id) == 0) {
            throw new ApiException(HttpStatus.NOT_FOUND, "收藏不存在：" + id);
        }
    }

    private String normalizeText(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }
}

package com.example.learning.common.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * 统一分页查询参数（Bean Validation 自动校验）。
 *
 * <ul>
 *   <li>page：页码，从 1 开始，最小 1；</li>
 *   <li>size：每页条数，最小 1，最大 100（防止大 size 消耗资源）。</li>
 * </ul>
 */
public class PageQuery {

    @Min(value = 1, message = "页码最小为 1")
    private int page = 1;

    @Min(value = 1, message = "每页条数最小为 1")
    @Max(value = 100, message = "每页条数最大为 100")
    private int size = 10;

    public PageQuery() {
    }

    public PageQuery(int page, int size) {
        this.page = page;
        this.size = size;
    }

    public int getPage() {
        return page;
    }

    public void setPage(int page) {
        this.page = page;
    }

    public int getSize() {
        return size;
    }

    public void setSize(int size) {
        this.size = size;
    }
}

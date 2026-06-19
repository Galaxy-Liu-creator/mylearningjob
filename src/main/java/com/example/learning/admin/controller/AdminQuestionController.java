package com.example.learning.admin.controller;

import com.example.learning.admin.dto.AdminQuestionVO;
import com.example.learning.admin.dto.IdVO;
import com.example.learning.admin.dto.ImportResultVO;
import com.example.learning.admin.dto.QuestionUpsertDTO;
import com.example.learning.admin.service.AdminQuestionService;
import com.example.learning.common.dto.PageQuery;
import com.example.learning.common.result.PageResult;
import com.example.learning.common.result.Result;
import com.example.learning.question.entity.QuestionType;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 契约 5.1 题目管理 /api/admin/questions（需 ROLE_ADMIN）
 */
@RestController
@RequestMapping("/api/admin/questions")
public class AdminQuestionController {

    private final AdminQuestionService adminQuestionService;

    public AdminQuestionController(AdminQuestionService adminQuestionService) {
        this.adminQuestionService = adminQuestionService;
    }

    /** 5.1.1 题目列表 */
    @GetMapping
    public Result<PageResult<AdminQuestionVO>> list(
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) QuestionType type,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer status,
            @Valid @ModelAttribute PageQuery pageQuery) {
        return Result.ok(adminQuestionService.list(categoryId, type, keyword, status, pageQuery.getPage(), pageQuery.getSize()));
    }

    /** 5.1.2 题目详情 */
    @GetMapping("/{id}")
    public Result<AdminQuestionVO> get(@PathVariable Long id) {
        return Result.ok(adminQuestionService.get(id));
    }

    /** 5.1.3 新增题目 */
    @PostMapping
    public Result<IdVO> create(@Valid @RequestBody QuestionUpsertDTO dto) {
        return Result.ok(new IdVO(adminQuestionService.create(dto)));
    }

    /** 5.1.4 修改题目 */
    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable Long id, @Valid @RequestBody QuestionUpsertDTO dto) {
        adminQuestionService.update(id, dto);
        return Result.ok();
    }

    /** 5.1.5 删除题目（软删） */
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        adminQuestionService.delete(id);
        return Result.ok();
    }

    /** 5.1.6 Excel 导入 */
    @PostMapping("/import")
    public Result<ImportResultVO> importExcel(@RequestPart("file") MultipartFile file,
                                              @RequestParam(required = false) Long setId) {
        return Result.ok(adminQuestionService.importExcel(file, setId));
    }

    /** 5.1.7 Excel 导出 */
    @GetMapping("/export")
    public void exportExcel(@RequestParam(required = false) Long categoryId,
                            HttpServletResponse response) {
        adminQuestionService.exportExcel(categoryId, response);
    }
}

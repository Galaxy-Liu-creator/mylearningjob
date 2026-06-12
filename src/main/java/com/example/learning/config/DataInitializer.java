package com.example.learning.config;

import com.example.learning.question.entity.Category;
import com.example.learning.question.entity.Question;
import com.example.learning.question.entity.QuestionOption;
import com.example.learning.question.entity.QuestionType;
import com.example.learning.question.repository.CategoryRepository;
import com.example.learning.question.repository.QuestionOptionRepository;
import com.example.learning.question.repository.QuestionRepository;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * 种子数据（仅当 user 表为空时注入）：
 * admin/admin123(ROLE_ADMIN)、student/student123(ROLE_USER)、
 * 2 个科目 × 3 章节、覆盖四种题型的示例题（高级财务认证主题）。
 */
@Slf4j
@Component
public class DataInitializer implements CommandLineRunner {

    private final UserRepository userRepository;
    private final CategoryRepository categoryRepository;
    private final QuestionRepository questionRepository;
    private final QuestionOptionRepository optionRepository;
    private final PasswordEncoder passwordEncoder;

    public DataInitializer(UserRepository userRepository,
                           CategoryRepository categoryRepository,
                           QuestionRepository questionRepository,
                           QuestionOptionRepository optionRepository,
                           PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.categoryRepository = categoryRepository;
        this.questionRepository = questionRepository;
        this.optionRepository = optionRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (userRepository.count() > 0) {
            return;
        }
        log.info("初始化种子数据（高级财务认证题库）...");
        seedUsers();
        seedCategoriesAndQuestions();
        log.info("种子数据初始化完成");
    }

    private void seedUsers() {
        User admin = new User();
        admin.setUsername("admin");
        admin.setPassword(passwordEncoder.encode("admin123"));
        admin.setNickname("管理员");
        admin.setRole("ROLE_ADMIN");
        admin.setStatus(1);
        userRepository.save(admin);

        User student = new User();
        student.setUsername("student");
        student.setPassword(passwordEncoder.encode("student123"));
        student.setNickname("学习者小李");
        student.setRole("ROLE_USER");
        student.setStatus(1);
        userRepository.save(student);
    }

    private void seedCategoriesAndQuestions() {
        // 科目一：财务会计
        Long accounting = category("财务会计", null, 1);
        Long chInvest = category("长期股权投资", accounting, 1);
        Long chConsolidation = category("合并财务报表", accounting, 2);
        Long chInstrument = category("金融工具", accounting, 3);
        // 科目二：财务管理
        Long finance = category("财务管理", null, 2);
        Long chBudget = category("资本预算", finance, 1);
        Long chValuation = category("企业估值", finance, 2);
        Long chRisk = category("风险管理", finance, 3);

        // ===== 长期股权投资 =====
        single(chInvest, "甲公司以银行存款 2,000 万元取得乙公司 30% 股权并能施加重大影响，另支付审计、评估费 20 万元。该长期股权投资的初始入账金额为多少万元？",
                "A", 3, "权益法下初始投资成本 = 支付对价 + 直接相关费用 = 2000 + 20 = 2020（万元）。",
                opt("A", "2,020"), opt("B", "2,000"), opt("C", "1,980"), opt("D", "2,040"));
        single(chInvest, "采用权益法核算长期股权投资时，被投资单位实现净利润，投资方应当按持股比例确认：",
                "B", 2, "权益法下按应享有被投资单位净损益的份额确认投资收益，同时调整长期股权投资账面价值。",
                opt("A", "营业外收入"), opt("B", "投资收益"), opt("C", "公允价值变动损益"), opt("D", "其他综合收益"));
        multiple(chInvest, "下列各项中，会导致权益法下长期股权投资账面价值发生增减变动的有：",
                "A,B,D", 3, "被投资方宣告分派现金股利冲减账面价值；实现净利润、其他综合收益变动按比例调增；股票股利不作账务处理。",
                opt("A", "被投资单位实现净利润"), opt("B", "被投资单位宣告分派现金股利"),
                opt("C", "被投资单位分派股票股利"), opt("D", "被投资单位其他综合收益增加"));
        judge(chInvest, "同一控制下企业合并形成的长期股权投资，应当按照合并日被合并方所有者权益在最终控制方合并财务报表中的账面价值份额作为初始投资成本。",
                "T", 3, "同一控制下合并以账面价值份额入账，差额调整资本公积，不确认损益。");
        essay(chInvest, "甲公司 2025 年 1 月 1 日以 5,400 万元取得乙公司 30% 股权并具有重大影响。当日乙公司可辨认净资产公允价值为 16,000 万元。2025 年乙公司实现净利润 2,000 万元，宣告现金股利 800 万元。要求：计算 2025 年末该长期股权投资的账面价值。",
                "初始成本 5,400 > 16,000×30% = 4,800，不调整。确认投资收益 2,000×30% = 600；冲减股利 800×30% = 240。期末账面价值 = 5,400 + 600 - 240 = 5,760（万元）。",
                4, "权益法三步：比较初始成本与份额、按净利润调增、按宣告股利调减。");

        // ===== 合并财务报表 =====
        single(chConsolidation, "母公司向子公司销售商品 1,000 万元，成本 800 万元，期末子公司全部未对外出售。合并报表中应抵销的未实现内部交易利润为多少万元？",
                "C", 3, "未实现利润 = 1,000 - 800 = 200（万元），存货全部未售出须全额抵销。",
                opt("A", "1,000"), opt("B", "800"), opt("C", "200"), opt("D", "0"));
        single(chConsolidation, "编制合并财务报表时，母公司长期股权投资与子公司所有者权益抵销后产生的借方差额，应当确认为：",
                "A", 3, "非同一控制下合并成本大于可辨认净资产公允价值份额的差额确认为商誉。",
                opt("A", "商誉"), opt("B", "营业外支出"), opt("C", "资本公积"), opt("D", "投资收益"));
        multiple(chConsolidation, "下列各项中，编制合并财务报表时应当抵销的有：",
                "A,B,C", 3, "内部债权债务、内部投资收益、内部交易未实现利润均须抵销；对外部第三方的交易不抵销。",
                opt("A", "母子公司之间的应收应付款项"), opt("B", "母公司对子公司的投资收益"),
                opt("C", "内部商品交易未实现利润"), opt("D", "子公司对外部客户的销售收入"));
        judge(chConsolidation, "少数股东权益在合并资产负债表中应当作为负债单独列示。",
                "F", 2, "少数股东权益属于所有者权益，在合并资产负债表所有者权益项下单独列示。");
        essay(chConsolidation, "母公司 2025 年 7 月 1 日以 9,000 万元取得子公司 80% 股权（非同一控制），购买日子公司可辨认净资产公允价值为 10,000 万元。要求：计算购买日合并报表应确认的商誉金额。",
                "商誉 = 合并成本 - 可辨认净资产公允价值 × 持股比例 = 9,000 - 10,000×80% = 9,000 - 8,000 = 1,000（万元）。",
                4, "部分商誉法下商誉 = 合并对价 - 应享有的可辨认净资产公允价值份额。");

        // ===== 金融工具 =====
        single(chInstrument, "企业以收取合同现金流量为目标持有金融资产，且合同现金流量仅为本金和利息的支付，该金融资产应分类为：",
                "B", 3, "通过 SPPI 测试且业务模式为收取合同现金流量的，以摊余成本计量。",
                opt("A", "以公允价值计量且其变动计入当期损益"), opt("B", "以摊余成本计量"),
                opt("C", "以公允价值计量且其变动计入其他综合收益"), opt("D", "可供出售金融资产"));
        multiple(chInstrument, "下列关于预期信用损失法（ECL）的表述中，正确的有：",
                "A,C", 4, "ECL 分三阶段：信用风险未显著增加按 12 个月计提；显著增加或已发生减值按整个存续期计提。",
                opt("A", "第一阶段按未来 12 个月预期信用损失计量减值准备"),
                opt("B", "所有金融资产均按整个存续期预期信用损失计量"),
                opt("C", "信用风险显著增加后按整个存续期预期信用损失计量"),
                opt("D", "预期信用损失只在实际发生违约时确认"));
        judge(chInstrument, "企业指定为以公允价值计量且其变动计入其他综合收益的非交易性权益工具投资，处置时其累计公允价值变动应转入当期损益。",
                "F", 4, "该类权益工具处置时累计利得或损失从其他综合收益转入留存收益，不得转入当期损益。");
        essay(chInstrument, "2025 年 1 月 1 日企业按 95 万元购入面值 100 万元、票面利率 4%、期限 3 年的债券（分类为摊余成本计量），实际利率约 5.8%。要求：计算 2025 年应确认的利息收入并写出计算过程。",
                "利息收入 = 期初摊余成本 × 实际利率 = 95 × 5.8% = 5.51（万元）；应收利息 = 100 × 4% = 4（万元）；差额 1.51 万元增加债券摊余成本，期末摊余成本 = 96.51 万元。",
                5, "摊余成本计量的核心：实际利率法确认利息收入，票面与实际之差调整账面。");

        // ===== 资本预算 =====
        single(chBudget, "某项目初始投资 500 万元，此后每年年末产生净现金流入 200 万元。不考虑折现，该项目的静态回收期为：",
                "C", 2, "静态回收期 = 500 / 200 = 2.5（年）。",
                opt("A", "1.5 年"), opt("B", "2 年"), opt("C", "2.5 年"), opt("D", "3 年"));
        single(chBudget, "净现值（NPV）法的决策规则是：",
                "A", 2, "NPV ≥ 0 表示项目报酬率不低于资本成本，应当接受；互斥项目选 NPV 最大者。",
                opt("A", "NPV 大于等于零时接受项目"), opt("B", "NPV 小于零时接受项目"),
                opt("C", "回收期越长越好"), opt("D", "内含报酬率低于资本成本时接受"));
        multiple(chBudget, "下列属于项目现金流量估算中应当考虑的现金流量的有：",
                "A,B,D", 3, "增量现金流原则：机会成本、营运资金垫支、期末残值均相关；沉没成本与决策无关。",
                opt("A", "机会成本"), opt("B", "营运资金垫支"), opt("C", "沉没成本"), opt("D", "设备期末残值收入"));
        judge(chBudget, "内含报酬率（IRR）是使项目净现值等于零的折现率。",
                "T", 2, "IRR 定义即 NPV=0 时的折现率，高于资本成本则项目可行。");
        essay(chBudget, "某项目初始投资 1,000 万元，第 1~3 年年末净现金流入分别为 400、500、600 万元，资本成本 10%。要求：计算该项目的净现值（NPV）并判断是否可行（保留两位小数，(P/F,10%,1)=0.9091，(P/F,10%,2)=0.8264，(P/F,10%,3)=0.7513）。",
                "NPV = 400×0.9091 + 500×0.8264 + 600×0.7513 - 1000 = 363.64 + 413.20 + 450.78 - 1000 = 227.62（万元）> 0，项目可行。",
                4, "NPV = Σ各年现金净流量现值 - 初始投资。");

        // ===== 企业估值 =====
        single(chValuation, "某公司预期下一年股利为每股 2 元，股利年增长率稳定为 4%，投资者要求报酬率为 9%。按股利固定增长模型（戈登模型），其每股价值为：",
                "B", 3, "V = D1 / (r - g) = 2 / (9% - 4%) = 40（元）。",
                opt("A", "22.2 元"), opt("B", "40 元"), opt("C", "50 元"), opt("D", "8 元"));
        multiple(chValuation, "下列属于相对估值法（乘数估值法）常用指标的有：",
                "A,B,C", 2, "P/E、P/B、EV/EBITDA 均为常用乘数；NPV 属于绝对估值/投资决策指标。",
                opt("A", "市盈率 P/E"), opt("B", "市净率 P/B"), opt("C", "EV/EBITDA"), opt("D", "净现值 NPV"));
        judge(chValuation, "自由现金流折现模型（DCF）中，折现率应当与现金流口径匹配：企业自由现金流用加权平均资本成本（WACC）折现。",
                "T", 3, "FCFF 配 WACC，FCFE 配股权资本成本，口径必须一致。");
        essay(chValuation, "某公司今年企业自由现金流（FCFF）为 800 万元，预计未来以 3% 永续增长，WACC 为 8%。要求：用永续增长模型估算企业价值。",
                "企业价值 = FCFF×(1+g) / (WACC - g) = 800×1.03 / (8% - 3%) = 824 / 0.05 = 16,480（万元）。",
                4, "永续增长模型：分子用下一期现金流，分母为折现率与增长率之差。");

        // ===== 风险管理 =====
        single(chRisk, "某资产的贝塔系数为 1.2，无风险利率为 3%，市场组合预期收益率为 8%。按资本资产定价模型（CAPM），该资产的必要报酬率为：",
                "C", 3, "R = 3% + 1.2 × (8% - 3%) = 3% + 6% = 9%。",
                opt("A", "8.0%"), opt("B", "8.6%"), opt("C", "9.0%"), opt("D", "12.6%"));
        multiple(chRisk, "下列措施中，属于风险对冲（套期保值）工具的有：",
                "A,B,D", 3, "远期、期货、期权均为衍生对冲工具；购买保险属于风险转移但不是衍生品对冲。",
                opt("A", "远期合约"), opt("B", "期货合约"), opt("C", "购买财产保险"), opt("D", "期权合约"));
        judge(chRisk, "通过增加投资组合中相关系数较低的资产数量，可以降低组合的非系统性风险。",
                "T", 2, "分散化能消除非系统性风险，但无法消除系统性（市场）风险。");
        essay(chRisk, "某组合由 A、B 两只股票等权重构成，预期收益率分别为 10% 和 6%，标准差分别为 20% 和 10%，相关系数为 0.2。要求：计算组合预期收益率与组合标准差（保留两位小数）。",
                "组合收益率 = 0.5×10% + 0.5×6% = 8%。组合方差 = 0.25×0.04 + 0.25×0.01 + 2×0.5×0.5×0.2×0.2×0.1 = 0.01 + 0.0025 + 0.002 = 0.0145，标准差 = √0.0145 ≈ 12.04%。",
                5, "组合标准差需考虑协方差项：σp² = w1²σ1² + w2²σ2² + 2w1w2ρσ1σ2。");
    }

    // ===== helpers =====

    private Long category(String name, Long parentId, int sort) {
        Category category = new Category();
        category.setName(name);
        category.setParentId(parentId);
        category.setSort(sort);
        return categoryRepository.save(category).getId();
    }

    private record Opt(String label, String content) {
    }

    private static Opt opt(String label, String content) {
        return new Opt(label, content);
    }

    private void single(Long categoryId, String content, String answer, int difficulty,
                        String analysis, Opt... options) {
        question(categoryId, QuestionType.SINGLE, content, answer, null, analysis, difficulty, options);
    }

    private void multiple(Long categoryId, String content, String answer, int difficulty,
                          String analysis, Opt... options) {
        question(categoryId, QuestionType.MULTIPLE, content, answer, null, analysis, difficulty, options);
    }

    private void judge(Long categoryId, String content, String answer, int difficulty, String analysis) {
        question(categoryId, QuestionType.JUDGE, content, answer, null, analysis, difficulty);
    }

    private void essay(Long categoryId, String content, String referenceAnswer, int difficulty, String analysis) {
        question(categoryId, QuestionType.ESSAY, content, null, referenceAnswer, analysis, difficulty);
    }

    private void question(Long categoryId, QuestionType type, String content, String answer,
                          String referenceAnswer, String analysis, int difficulty, Opt... options) {
        Question question = new Question();
        question.setCategoryId(categoryId);
        question.setType(type);
        question.setContent(content);
        question.setAnswer(answer);
        question.setReferenceAnswer(referenceAnswer);
        question.setAnalysis(analysis);
        question.setDifficulty(difficulty);
        question.setStatus(1);
        questionRepository.save(question);

        if (options.length > 0) {
            List<QuestionOption> entities = new ArrayList<>(options.length);
            for (Opt opt : options) {
                QuestionOption option = new QuestionOption();
                option.setQuestionId(question.getId());
                option.setLabel(opt.label());
                option.setContent(opt.content());
                entities.add(option);
            }
            optionRepository.saveAll(entities);
        }
    }
}

package com.example.learning.study.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.config.CacheConfig;
import com.example.learning.question.entity.*;
import com.example.learning.question.repository.*;
import com.example.learning.study.dto.StudyStatsVO;
import com.example.learning.support.*;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cache.CacheManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"app.jwt.secret=test-only-jwt-secret-at-least-32-bytes-long-for-contexts","app.security.password.pwned-check-enabled=false","app.import-upload.worker.enabled=false"})
@AutoConfigureMockMvc @Transactional
class AnnualStudyStatsIntegrationTest extends AbstractMySqlRedisIntegrationTest {
    @Autowired StudyService service;
    @Autowired UserRepository users;
    @Autowired CategoryRepository categories;
    @Autowired QuestionRepository questions;
    @Autowired AnswerRecordRepository records;
    @Autowired JdbcTemplate jdbc;
    @Autowired CacheManager cache;
    @Autowired MockMvc mvc;
    User owner,other;
    Question question;
    @BeforeEach void setup() {
        clearCache();
        owner=users.saveAndFlush(TestPrincipals.persistedUser(TestDataNames.username("annual"),"ROLE_USER"));
        other=users.saveAndFlush(TestPrincipals.persistedUser(TestDataNames.username("annualother"),"ROLE_USER"));
        var category=new Category();category.setName("Annual statistics");category.setSort(0);category=categories.saveAndFlush(category);
        question=new Question();question.setCategoryId(category.getId());question.setType(QuestionType.JUDGE);question.setContent("Annual statistics question");question.setAnswer("T");question.setDifficulty(3);question.setStatus(1);question=questions.saveAndFlush(question);
    }
    @AfterEach void clearCache() { cache.getCache(CacheConfig.CACHE_STUDY_STATS).clear(); }
    void answer(User user,LocalDate date,Boolean correct) {
        var record=new AnswerRecord();record.setUserId(user.getId());record.setQuestionId(question.getId());record.setUserAnswer("T");record.setCorrect(correct);record=records.saveAndFlush(record);
        jdbc.update("update answer_record set created_at=? where id=?",date.atTime(12,0),record.getId());
    }
    org.springframework.security.core.Authentication actor(User user) {
        return TestPrincipals.authentication(TestPrincipals.user(user.getId(),user.getUsername(),"ROLE_USER"));
    }
    @Test void annualSeriesIncludesOldAnswersAndExcludesOutsideBoundaryAndOtherUsers() {
        LocalDate today=LocalDate.now();answer(owner,today,true);answer(owner,today.minusDays(90),true);answer(owner,today.minusDays(365),false);answer(owner,today.minusDays(366),true);answer(other,today,true);
        var daily=service.dailyStats(owner.getId(),366);
        assertEquals(366,daily.size());assertEquals(today.minusDays(365),daily.getFirst().date());assertEquals(today,daily.getLast().date());
        assertEquals(3,daily.stream().mapToLong(StudyStatsVO.DailyStat::count).sum());assertEquals(2,daily.stream().mapToLong(StudyStatsVO.DailyStat::correct).sum());
        assertEquals(0,daily.get(1).count());assertEquals(1,service.dailyStats(owner.getId(),1).size());
        for(int i=1;i<daily.size();i++)assertEquals(daily.get(i-1).date().plusDays(1),daily.get(i).date());
    }
    @Test void defaultContractRemainsThirtyDaysAndExplicitAnnualRequestUsesSameOverview() throws Exception {
        LocalDate today=LocalDate.now();answer(owner,today,true);answer(owner,today.minusDays(90),false);
        mvc.perform(get("/api/study/stats").with(authentication(actor(owner)))).andExpect(status().isOk()).andExpect(jsonPath("$.data.daily.length()").value(30)).andExpect(jsonPath("$.data.totalAnswered").value(2));
        mvc.perform(get("/api/study/stats").param("days","366").with(authentication(actor(owner)))).andExpect(status().isOk()).andExpect(jsonPath("$.data.daily.length()").value(366)).andExpect(jsonPath("$.data.totalAnswered").value(2));
        assertEquals(30,service.stats(owner.getId()).daily().size());
    }
    @Test void annualHttpIsAuthenticatedAndScopedToCurrentUser() throws Exception {
        answer(owner,LocalDate.now(),true);answer(owner,LocalDate.now(),false);answer(other,LocalDate.now(),true);
        mvc.perform(get("/api/study/stats").param("days","366")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/study/stats").param("days","366").with(authentication(actor(other)))).andExpect(status().isOk()).andExpect(jsonPath("$.data.totalAnswered").value(1)).andExpect(jsonPath("$.data.daily[365].count").value(1));
    }
    @Test void invalidWindowsFailAtHttpAndServiceBoundaries() throws Exception {
        for(String value:new String[]{"0","367","-1","1000000"}) mvc.perform(get("/api/study/stats").param("days",value).with(authentication(actor(owner)))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40000));
        assertThrows(BusinessException.class,()->service.dailyStats(owner.getId(),0));assertThrows(BusinessException.class,()->service.dailyStats(owner.getId(),367));
    }
}

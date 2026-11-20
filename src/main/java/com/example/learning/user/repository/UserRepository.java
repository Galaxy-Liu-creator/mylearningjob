package com.example.learning.user.repository;

import com.example.learning.user.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

import java.util.Optional;
import java.util.List;

public interface UserRepository extends JpaRepository<User, Long>, JpaSpecificationExecutor<User> {

    Optional<User> findByUsername(String username);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.username = :username")
    Optional<User> findByUsernameForUpdate(@Param("username") String username);

    Optional<User> findByEmail(String email);

    Optional<User> findByEmailAndEmailVerifiedTrue(String email);

    List<User> findTop2ByPhoneAndPhoneVerifiedTrue(String phone);

    boolean existsByUsername(String username);

    boolean existsByRole(String role);

    boolean existsByEmailAndIdNot(String email, Long id);

    boolean existsByPhoneAndIdNot(String phone, Long id);
    boolean existsByPhoneAndDeleted(String phone, Integer deleted);
}

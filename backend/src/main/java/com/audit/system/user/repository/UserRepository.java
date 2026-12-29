package com.audit.system.user.repository;

import com.audit.system.user.entity.RoleName;
import com.audit.system.user.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long>, JpaSpecificationExecutor<User> {
    @EntityGraph(attributePaths = "roles")
    Optional<User> findByEmail(String email);

    @EntityGraph(attributePaths = "roles")
    List<User> findByActiveTrueOrderByLastNameAscFirstNameAscIdAsc();

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByRoles_Name(RoleName name);

    @EntityGraph(attributePaths = "roles")
    Optional<User> findByEmailIgnoreCase(String email);

    @EntityGraph(attributePaths = {"department", "roles"})
    Optional<User> findWithDetailsById(Long id);

    @Override
    @EntityGraph(attributePaths = {"department", "roles"})
    Page<User> findAll(Specification<User> spec, Pageable pageable);
}

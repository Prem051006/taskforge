package com.prem.taskforge;

import jakarta.persistence.*;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

@Entity
@Table(name = "taskforge_accounts")
class Account {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(unique = true, nullable = false)
    private String username;
    @Column(nullable = false)
    private String passwordHash;
    @Column(unique = true)
    private String apiDigest;

    String name() { return username; }
    void changeKey(String digest) { apiDigest = digest; }

    protected Account() {}
    Account(String username, String passwordHash) {
        this.username = username;
        this.passwordHash = passwordHash;
    }
    String hash() { return passwordHash; }
}

interface Accounts extends JpaRepository<Account, Long> {
    Optional<Account> findByApiDigest(String apiDigest);
    Optional<Account> findByUsername(String username);
}

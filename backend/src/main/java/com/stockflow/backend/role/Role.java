package com.stockflow.backend.role;
import jakarta.persistence.*;

@Entity
@Table(name = "roles")
public class Role {
    @Id
    private Long id;
    @Column(nullable = false, unique = true, length = 30)
    private String code;
    @Column(nullable = false, length = 50)
    private String name;
}

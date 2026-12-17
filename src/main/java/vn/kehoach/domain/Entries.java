package vn.kehoach.domain;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;

final class Entries {
    private Entries() {}

    record Project(
        @NotBlank @Size(max=160) String name,
        @NotNull @Pattern(regexp="[A-Z0-9_-]{1,24}") String code,
        @NotNull LocalDate start, @NotNull LocalDate end,
        @NotNull @Min(0) @Max(999999999999999L) Long budget,
        @NotNull @Pattern(regexp="ACTIVE|PAUSED|DONE") String status,
        @Size(max=4000) String description
    ) {}

    record Person(
        @NotBlank @Size(max=120) String name,
        @NotBlank @Size(max=100) String role,
        @NotNull @Digits(integer=3,fraction=2) @Min(0) @Max(168) BigDecimal capacity,
        @NotNull @Min(0) @Max(999999999) Long rate
    ) {}

    record Task(
        @NotNull @Positive Long projectId,
        @NotBlank @Size(max=240) String title,
        @NotNull @Positive Long personId,
        @NotNull LocalDate start, @NotNull LocalDate end,
        @NotNull @Pattern(regexp="TODO|DOING|REVIEW|DONE") String status,
        @NotNull @Pattern(regexp="LOW|MEDIUM|HIGH") String priority,
        @NotNull @Digits(integer=5,fraction=2) @Min(0) BigDecimal hours,
        @NotNull @Digits(integer=5,fraction=2) @Min(0) BigDecimal spent,
        @Size(max=4000) String description
    ) {}

    record Risk(
        @NotNull @Positive Long projectId,
        @NotBlank @Size(max=240) String title,
        @NotNull @Positive Long personId,
        @NotNull @Min(1) @Max(5) Integer probability,
        @NotNull @Min(1) @Max(5) Integer impact,
        @Size(max=4000) String response,
        @NotNull @Pattern(regexp="OPEN|MITIGATING|CLOSED") String status
    ) {}

    record Cost(
        @NotNull @Positive Long projectId,
        @NotBlank @Size(max=240) String title,
        @NotNull @Min(1) @Max(999999999999999L) Long amount,
        @NotNull LocalDate date,
        @NotBlank @Size(max=100) String category,
        @NotNull @Pattern(regexp="PENDING|APPROVED|REJECTED") String status
    ) {}
}

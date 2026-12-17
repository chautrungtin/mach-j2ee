package vn.kehoach.domain;

import java.util.*;
import java.util.stream.Collectors;

import static vn.kehoach.domain.Entries.*;

// Only entries declared here can contribute identifiers to SQL.
enum Register {
    projects(Project.class, "dự án"),
    people(Person.class, "nhân sự"),
    tasks(Task.class, "công việc"),
    risks(Risk.class, "rủi ro"),
    costs(Cost.class, "chi phí");

    final Class<?> type;
    final String label;
    final List<String> keys;
    final String read, insert, update;

    Register(Class<?> type, String label) {
        this.type = type;
        this.label = label;
        keys = Arrays.stream(type.getRecordComponents()).map(c -> c.getName()).toList();
        String columns = keys.stream().map(Register::column).collect(Collectors.joining(","));
        String params = keys.stream().map(k -> ":" + k).collect(Collectors.joining(","));
        String changes = keys.stream().map(k -> column(k) + "=:" + k).collect(Collectors.joining(","));
        String projection = keys.stream().map(k -> column(k) + " AS \"" + k + "\"").collect(Collectors.joining(","));
        read = "SELECT id AS \"id\", version AS \"version\"," + projection + " FROM " + name();
        insert = "INSERT INTO " + name() + " (" + columns + ") VALUES (" + params + ")";
        update = "UPDATE " + name() + " SET version=version+1," + changes + " WHERE id=:id AND version=:version";
    }

    private static String column(String key) {
        return switch (key) {
            case "projectId" -> "project_id";
            case "personId" -> "person_id";
            case "role" -> "job_role";
            case "start" -> "start_date";
            case "end" -> "end_date";
            case "date" -> "incurred_on";
            default -> key;
        };
    }
}

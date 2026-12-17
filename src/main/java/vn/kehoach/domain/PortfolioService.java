package vn.kehoach.domain;

import java.time.*;
import java.util.*;
import org.springframework.beans.DirectFieldAccessor;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import jakarta.validation.Validator;
import com.fasterxml.jackson.databind.*;

@Service
@Transactional
class PortfolioService {
    private final PortfolioRepository repo;
    private final ObjectMapper mapper;
    private final Validator validator;

    PortfolioService(PortfolioRepository repo, ObjectMapper mapper, Validator validator) {
        this.repo = repo;
        this.mapper = mapper.copy().disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        this.validator = validator;
    }

    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public Map<String,Object> snapshot() {
        return repo.snapshot();
    }

    public Map<String,Object> save(Register register, Long id, com.fasterxml.jackson.databind.node.ObjectNode body, String actor) {
        var version = body.remove("version");
        var suppliedId = body.remove("id");
        if (id != null && (version == null || !version.isIntegralNumber() || !version.canConvertToLong() ||
                version.longValue() < 0)) throw new IllegalArgumentException();
        if (id != null && suppliedId != null && (!suppliedId.isIntegralNumber() ||
                !suppliedId.canConvertToLong() || suppliedId.longValue() != id)) throw new IllegalArgumentException();

        Object row = mapper.convertValue(body, register.type);
        if (!validator.validate(row).isEmpty()) throw new IllegalArgumentException();
        validateSchedule(row,id);
        var bean = new DirectFieldAccessor(row);
        var fields = new HashMap<String,Object>();
        for (String key : register.keys) {
            Object value = bean.getPropertyValue(key);
            fields.put(key, value == null ? "" : value instanceof String s ? s.strip() : value);
        }
        boolean creating = id == null;
        if (creating) {
            id = repo.create(register,fields);
        } else {
            fields.put("id",id);
            fields.put("version",version.longValue());
            if (!repo.replace(register,fields)) throw new OptimisticLockingFailureException("version");
        }
        repo.audit(actor,creating ? "Thêm" : "Cập nhật",register,id,fields);
        return repo.find(register,id,false);
    }

    private void validateSchedule(Object row, Long id) {
        // Serialize changes to project dates and task assignments on the parent row.
        if (row instanceof Entries.Task task) {
            var project = repo.find(Register.projects,task.projectId(),true);
            if (task.start().isAfter(task.end()) ||
                task.start().isBefore(LocalDate.parse(project.get("start").toString())) ||
                task.end().isAfter(LocalDate.parse(project.get("end").toString()))) throw new BadSchedule();
        } else if (row instanceof Entries.Project project) {
            if (project.start().isAfter(project.end())) throw new BadSchedule();
            if (id != null) {
                repo.find(Register.projects,id,true);
                if (repo.hasOutsideTasks(id,project.start(),project.end())) throw new BadSchedule();
            }
        }
    }

    public void delete(Register register, long id, long version, String actor) {
        var row = repo.find(register,id,true);
        if (!repo.delete(register,id,version)) throw new OptimisticLockingFailureException("version");
        repo.audit(actor,"Xóa",register,id,row);
    }

    static class BadSchedule extends RuntimeException {}
}

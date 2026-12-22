package yessethome.kz.plan;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import yessethome.kz.auth.AdminOnly;
import yessethome.kz.auth.AuthUser;
import yessethome.kz.common.ApiException;
import yessethome.kz.common.Check;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Tasks, content plan and launch checklist. Read: seller + admin; write: admin (hidden in the UI for now). */
@RestController
@RequestMapping("/api/v1/plan-items")
public class PlanItemController {

    static final Set<String> BOARDS = Set.of("tasks", "content", "launch");

    public record PlanItem(String id, String board, String title, String tag,
                           @JsonInclude(JsonInclude.Include.ALWAYS) LocalDate dueDate, boolean done,
                           @JsonInclude(JsonInclude.Include.NON_NULL) String owner,
                           @JsonInclude(JsonInclude.Include.NON_NULL) String format,
                           String note) {}

    public record Input(String id, String board, String title, String tag, String dueDate, Boolean done,
                        String owner, String format, String note) {}

    private static final RowMapper<PlanItem> MAPPER = (rs, i) -> new PlanItem(rs.getString("id"), rs.getString("board"),
            rs.getString("title"), rs.getString("tag"), rs.getObject("due_date", LocalDate.class), rs.getBoolean("done"),
            rs.getString("owner"), rs.getString("format"), rs.getString("note"));

    private final JdbcClient jdbc;

    public PlanItemController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping
    public List<PlanItem> list(AuthUser user, @RequestParam(required = false) String board) {
        if (board == null || board.isBlank()) return jdbc.sql("select * from plan_items order by seq").query(MAPPER).list();
        if (!BOARDS.contains(board)) throw ApiException.validation("board", "Неизвестная доска.");
        return jdbc.sql("select * from plan_items where board = :board order by seq").param("board", board).query(MAPPER).list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public PlanItem create(@AdminOnly AuthUser user, @RequestBody Input b) {
        PlanItem item = validate(Check.clientIdOrNew(b.id()), b);
        try {
            jdbc.sql("""
                            insert into plan_items (id, board, title, tag, due_date, done, owner, format, note)
                            values (:id, :board, :title, :tag, :dueDate, :done, :owner, :format, :note)""")
                    .params(params(item)).update();
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("Запись с таким id уже существует.");
        }
        return item;
    }

    @PutMapping("/{itemId}")
    @Transactional
    public PlanItem update(@AdminOnly AuthUser user, @PathVariable String itemId, @RequestBody Input b) {
        boolean exists = jdbc.sql("select exists(select 1 from plan_items where id = :id)")
                .param("id", itemId).query(Boolean.class).single();
        if (!exists) throw ApiException.notFoundFem("Запись");
        PlanItem item = validate(itemId, b);
        jdbc.sql("""
                        update plan_items set board = :board, title = :title, tag = :tag, due_date = :dueDate,
                            done = :done, owner = :owner, format = :format, note = :note
                        where id = :id""")
                .params(params(item)).update();
        return item;
    }

    @DeleteMapping("/{itemId}")
    public ResponseEntity<Void> delete(@AdminOnly AuthUser user, @PathVariable String itemId) {
        int n = jdbc.sql("delete from plan_items where id = :id").param("id", itemId).update();
        if (n == 0) throw ApiException.notFoundFem("Запись");
        return ResponseEntity.noContent().build();
    }

    private static PlanItem validate(String id, Input b) {
        if (b.board() == null || !BOARDS.contains(b.board())) throw ApiException.validation("board", "Выберите доску.");
        String title = Check.required(b.title(), 160, "title", "Укажите название.", "Название — не длиннее 160 символов.");
        if (b.tag() == null) throw ApiException.validation("tag", "Укажите метку.");
        String tag = Check.optional(b.tag(), 80, "tag", "Метка — не длиннее 80 символов.");
        if (b.done() == null) throw ApiException.validation("done", "Укажите, выполнено ли.");
        LocalDate due = null;
        if (b.dueDate() != null && !b.dueDate().isBlank()) {
            try {
                due = LocalDate.parse(b.dueDate().strip());
            } catch (DateTimeParseException e) {
                throw ApiException.validation("dueDate", "Дата в формате ГГГГ-ММ-ДД.");
            }
        }
        String owner = Check.nullable(b.owner(), 80, "owner", "Ответственный — не длиннее 80 символов.");
        String format = Check.nullable(b.format(), 80, "format", "Формат — не длиннее 80 символов.");
        String note = Check.optional(b.note(), 3000, "note", "Заметка — не длиннее 3000 символов.");
        return new PlanItem(id, b.board(), title, tag, due, b.done(), owner, format, note);
    }

    private static Map<String, Object> params(PlanItem p) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", p.id());
        m.put("board", p.board());
        m.put("title", p.title());
        m.put("tag", p.tag());
        m.put("dueDate", p.dueDate());
        m.put("done", p.done());
        m.put("owner", p.owner());
        m.put("format", p.format());
        m.put("note", p.note());
        return m;
    }
}

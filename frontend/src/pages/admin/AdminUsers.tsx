import { FormEvent, useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { api } from "../../api";
import { ROLE_LABELS, Role, User } from "../../types";
import { Empty, ErrorAlert, SuccessAlert, SearchBox } from "../../components/ui";
import SearchSelect from "../../components/SearchSelect";
import PageIntro from "../../components/PageIntro";

export default function AdminUsers() {
  const [users, setUsers] = useState<User[]>([]);
  const [filter, setFilter] = useState<string>("");
  const [searchQuery, setSearchQuery] = useState<string>("");
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);

  const [email, setEmail] = useState("");
  const [fullName, setFullName] = useState("");
  const [password, setPassword] = useState("");
  const [role, setRole] = useState<Role>("STUDENT");
  const [curatorId, setCuratorId] = useState("");
  const [targetScore, setTargetScore] = useState("");

  const [parentId, setParentId] = useState("");
  const [studentId, setStudentId] = useState("");

  async function load() {
    try {
      setUsers(await api<User[]>("/api/admin/users"));
    } catch (e) {
      setError(e instanceof Error ? e.message : "Ошибка загрузки");
    }
  }

  useEffect(() => {
    load();
  }, []);

  async function createUser(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setSuccess(null);
    try {
      const body: any = { email, fullName, password, role };
      if (role === "STUDENT") {
        if (curatorId) body.curatorId = Number(curatorId);
        if (targetScore) body.targetScore = Number(targetScore);
      }
      await api("/api/admin/users", { method: "POST", body });
      setSuccess(`Пользователь ${fullName} создан`);
      setEmail("");
      setFullName("");
      setPassword("");
      setCuratorId("");
      setTargetScore("");
      load();
    } catch (e) {
      setError(e instanceof Error ? e.message : "Ошибка");
    }
  }

  async function toggleActive(u: User) {
    setError(null);
    try {
      await api(`/api/admin/users/${u.id}`, { method: "PUT", body: { active: !u.active } });
      load();
    } catch (e) {
      setError(e instanceof Error ? e.message : "Ошибка");
    }
  }

  async function deleteUser(u: User) {
    if (!confirm(`Вы уверены, что хотите удалить пользователя ${u.fullName}? Это действие необратимо и удалит все связанные данные (назначения, решения, связи с родителями/кураторами).`)) {
      return;
    }
    setError(null);
    try {
      await api(`/api/admin/users/${u.id}`, { method: "DELETE" });
      setSuccess(`Пользователь ${u.fullName} удален`);
      load();
    } catch (e) {
      setError(e instanceof Error ? e.message : "Ошибка удаления");
    }
  }

  async function linkParent(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setSuccess(null);
    try {
      await api("/api/admin/parent-links", {
        method: "POST",
        body: { parentId: Number(parentId), studentId: Number(studentId) },
      });
      setSuccess("Родитель привязан к ученику");
      setParentId("");
      setStudentId("");
    } catch (e) {
      setError(e instanceof Error ? e.message : "Ошибка");
    }
  }

  const shown = users
    .filter((u) => !filter || u.role === filter)
    .filter((u) => {
      if (!searchQuery) return true;
      const query = searchQuery.toLowerCase();
      return (
        u.fullName.toLowerCase().includes(query) ||
        u.email.toLowerCase().includes(query) ||
        u.id.toString().includes(query)
      );
    });
  const parents = users.filter((u) => u.role === "PARENT");
  const students = users.filter((u) => u.role === "STUDENT");

  return (
    <div style={{ maxWidth: "100%", width: "100%" }}>
      <PageIntro eyebrow="Администрирование / доступ" title="Пользователи" description="Ученики, кураторы и родители, их статусы и связи." />
      <ErrorAlert message={error} />
      <SuccessAlert message={success} />

      <details className="card admin-action-card">
        <summary>Создать пользователя <span aria-hidden="true">＋</span></summary>
        <form onSubmit={createUser}>
          <div className="row">
            <div className="field">
              <label>ФИО</label>
              <input value={fullName} onChange={(e) => setFullName(e.target.value)} required />
            </div>
            <div className="field">
              <label>Email</label>
              <input type="email" value={email} onChange={(e) => setEmail(e.target.value)} required />
            </div>
          </div>
          <div className="row">
            <div className="field">
              <label>Пароль (мин. 8 символов)</label>
              <input type="password" value={password} onChange={(e) => setPassword(e.target.value)} minLength={8} required />
            </div>
            <div className="field">
              <label>Роль</label>
              <select value={role} onChange={(e) => setRole(e.target.value as Role)}>
                {Object.entries(ROLE_LABELS).map(([value, label]) => (
                  <option key={value} value={value}>{label}</option>
                ))}
              </select>
            </div>
          </div>
          {role === "STUDENT" && (
            <>
              <div className="field">
                <label>Куратор (необязательно)</label>
                <SearchSelect
                  options={users.filter((u) => u.role === "CURATOR").map((u) => ({ value: String(u.id), label: `${u.fullName} (${u.email})` }))}
                  value={curatorId}
                  onChange={setCuratorId}
                  placeholder="Выберите куратора..."
                />
              </div>
              <div className="field">
                <label>Целевой балл (0-100, необязательно)</label>
                <input
                  type="number"
                  min="0"
                  max="100"
                  value={targetScore}
                  onChange={(e) => setTargetScore(e.target.value)}
                  placeholder="Цель ЕГЭ"
                />
              </div>
            </>
          )}
          <button type="submit">Создать</button>
        </form>
      </details>

      <details className="card admin-action-card">
        <summary>Привязать родителя к ученику <span aria-hidden="true">＋</span></summary>
        <form onSubmit={linkParent}>
          <div className="row">
            <div className="field">
              <label>Родитель</label>
              <SearchSelect
                options={parents.map((p) => ({ value: String(p.id), label: p.fullName, hint: p.email }))}
                value={parentId}
                onChange={setParentId}
                placeholder="Начните вводить имя или email…"
                required
              />
            </div>
            <div className="field">
              <label>Ученик</label>
              <SearchSelect
                options={students.map((s) => ({ value: String(s.id), label: s.fullName, hint: s.email }))}
                value={studentId}
                onChange={setStudentId}
                placeholder="Начните вводить имя или email…"
                required
              />
            </div>
          </div>
          <button type="submit">Привязать</button>
        </form>
      </details>

      <div className="toolbar admin-user-toolbar">
        <h2 style={{ margin: 0 }}>Список пользователей <span className="section-count">{shown.length}</span></h2>
        <div className="admin-user-search">
          <SearchBox
            value={searchQuery}
            onChange={setSearchQuery}
            placeholder="Поиск по имени, email, ID..."
          />
          <select style={{ width: 240 }} value={filter} onChange={(e) => setFilter(e.target.value)}>
            <option value="">Все роли</option>
            {Object.entries(ROLE_LABELS).map(([value, label]) => (
              <option key={value} value={value}>{label}</option>
            ))}
          </select>
        </div>
      </div>
      <div className="card" style={{ padding: 0 }}>
        {shown.length === 0 ? (
          <Empty text="Пользователей нет" />
        ) : (
          <div className="table-wrapper">
            <table className="responsive-records admin-users-table" style={{ tableLayout: "fixed" }}>
              <colgroup>
                <col style={{ width: "60px" }} />
                <col style={{ width: "18%" }} />
                <col style={{ width: "22%" }} />
                <col style={{ width: "12%" }} />
                <col style={{ width: "12%" }} />
                <col style={{ width: "300px" }} />
              </colgroup>
              <thead>
                <tr>
                  <th>ID</th><th>ФИО</th><th>Email</th><th style={{ textAlign: "center" }}>Роль</th><th style={{ paddingLeft: "20px" }}>Статус</th><th></th>
                </tr>
              </thead>
              <tbody>
                {shown.map((u) => (
                  <tr key={u.id}>
                    <td data-label="ID">{u.id}</td>
                    <td data-label="ФИО" style={{ overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap" }}>{u.fullName}</td>
                    <td data-label="Email" style={{ overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap" }}>{u.email}</td>
                    <td data-label="Роль" style={{ textAlign: "center" }}>{ROLE_LABELS[u.role]}</td>
                    <td data-label="Статус" style={{ paddingLeft: "20px" }}>
                      <div style={{ display: "flex", justifyContent: "flex-start" }}>
                        {u.active
                          ? <span className="badge green" style={{ minWidth: "90px", justifyContent: "center" }}>Активен</span>
                          : <span className="badge red" style={{ minWidth: "90px", justifyContent: "center" }}>Отключён</span>}
                      </div>
                    </td>
                    <td data-label="Действия" style={{ textAlign: "right" }}>
                      <div style={{ display: "flex", gap: 8, justifyContent: "flex-end", alignItems: "center", flexWrap: "nowrap", minWidth: "280px" }}>
                        {u.role === "STUDENT" && (
                          <Link to={`/admin/students/${u.id}`}>
                            <span className="button-link small">
                              Карточка
                            </span>
                          </Link>
                        )}
                        {u.role === "CURATOR" && (
                          <Link to={`/admin/curators/${u.id}`}>
                            <span className="button-link small">
                              Карточка
                            </span>
                          </Link>
                        )}
                        {u.role === "PARENT" && (
                          <Link to={`/admin/parents/${u.id}`}>
                            <span className="button-link small">
                              Карточка
                            </span>
                          </Link>
                        )}
                        <label className="toggle-switch" aria-label={`${u.active ? "Отключить" : "Включить"} пользователя ${u.fullName}`}>
                          <input 
                            type="checkbox" 
                            checked={u.active} 
                            onChange={() => toggleActive(u)}
                          />
                          <span className="toggle-slider"></span>
                        </label>
                        <button 
                          className="small danger" 
                          onClick={() => deleteUser(u)}
                          style={{ minWidth: "70px" }}
                        >
                          Удалить
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  );
}

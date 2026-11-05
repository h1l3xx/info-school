import { useEffect, useState } from "react";
import { Navigate, NavLink, Route, Routes } from "react-router-dom";
import { useAuth } from "./auth";
import { ROLE_LABELS } from "./types";
import LoginPage from "./pages/LoginPage";
import AdminUsers from "./pages/admin/AdminUsers";
import AdminCourses from "./pages/admin/AdminCourses";
import AdminCourseDetail from "./pages/admin/AdminCourseDetail";
import AdminHomeworkNew from "./pages/admin/AdminHomeworkNew";
import AdminTaskBank from "./pages/admin/AdminTaskBank";
import AdminStats from "./pages/admin/AdminStats";
import AdminReleaseNotes from "./pages/admin/AdminReleaseNotes";
import AdminTopics from "./pages/admin/AdminTopics";
import AdminStudentDetail from "./pages/admin/AdminStudentDetail";
import AdminCuratorDetail from "./pages/admin/AdminCuratorDetail";
import AdminParentDetail from "./pages/admin/AdminParentDetail";
import StudentCourses from "./pages/student/StudentCourses";
import StudentCourseDetail from "./pages/student/StudentCourseDetail";
import StudentAssignments from "./pages/student/StudentAssignments";
import StudentTest from "./pages/student/StudentTest";
import StudentTaskBank from "./pages/student/StudentTaskBank";
import StudentBankTask from "./pages/student/StudentBankTask";
import StudentStats from "./pages/student/StudentStats";
import CuratorAssignments from "./pages/curator/CuratorAssignments";
import CuratorSubmission from "./pages/curator/CuratorSubmission";
import CuratorControl from "./pages/curator/CuratorControl";
import ParentHome from "./pages/parent/ParentHome";
import ChangePassword from "./pages/ChangePassword";
import BrandMark from "./components/BrandMark";

const HOME_BY_ROLE: Record<string, string> = {
  ADMIN: "/admin/courses",
  CURATOR: "/curator/assignments",
  STUDENT: "/student/courses",
  PARENT: "/parent",
};

const icon = {
  book: (
    <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
      <path d="M4 19.5A2.5 2.5 0 0 1 6.5 17H20" /><path d="M6.5 2H20v20H6.5A2.5 2.5 0 0 1 4 19.5v-15A2.5 2.5 0 0 1 6.5 2z" />
    </svg>
  ),
  users: (
    <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
      <path d="M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2" /><circle cx="9" cy="7" r="4" /><path d="M23 21v-2a4 4 0 0 0-3-3.87" /><path d="M16 3.13a4 4 0 0 1 0 7.75" />
    </svg>
  ),
  chart: (
    <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
      <line x1="18" y1="20" x2="18" y2="10" /><line x1="12" y1="20" x2="12" y2="4" /><line x1="6" y1="20" x2="6" y2="14" />
    </svg>
  ),
  tag: (
    <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
      <path d="M20.59 13.41l-7.17 7.17a2 2 0 0 1-2.83 0L2 12V2h10l8.59 8.59a2 2 0 0 1 0 2.82z" /><line x1="7" y1="7" x2="7.01" y2="7" />
    </svg>
  ),
  clipboard: (
    <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
      <path d="M16 4h2a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h2" /><rect x="8" y="2" width="8" height="4" rx="1" ry="1" />
    </svg>
  ),
  notes: (
    <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
      <path d="M8 3H5a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2V8l-5-5H8z" /><path d="M16 3v5h5" /><path d="M8 13h8M8 17h8" />
    </svg>
  ),
  heart: (
    <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
      <path d="M20.84 4.61a5.5 5.5 0 0 0-7.78 0L12 5.67l-1.06-1.06a5.5 5.5 0 0 0-7.78 7.78l1.06 1.06L12 21.23l7.78-7.78 1.06-1.06a5.5 5.5 0 0 0 0-7.78z" />
    </svg>
  ),
  sun: (
    <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
      <circle cx="12" cy="12" r="5" /><line x1="12" y1="1" x2="12" y2="3" /><line x1="12" y1="21" x2="12" y2="23" /><line x1="4.22" y1="4.22" x2="5.64" y2="5.64" /><line x1="18.36" y1="18.36" x2="19.78" y2="19.78" /><line x1="1" y1="12" x2="3" y2="12" /><line x1="21" y1="12" x2="23" y2="12" /><line x1="4.22" y1="19.78" x2="5.64" y2="18.36" /><line x1="18.36" y1="5.64" x2="19.78" y2="4.22" />
    </svg>
  ),
  moon: (
    <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
      <path d="M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z" />
    </svg>
  ),
  key: (
    <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
      <path d="m15.5 7.5 2.3 2.3a1 1 0 0 0 1.4 0l2.1-2.1a1 1 0 0 0 0-1.4L19 4" /><path d="m21 2-9.6 9.6" /><circle cx="7.5" cy="15.5" r="5.5" />
    </svg>
  ),
  menu: (
    <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
      <line x1="3" y1="12" x2="21" y2="12" /><line x1="3" y1="6" x2="21" y2="6" /><line x1="3" y1="18" x2="21" y2="18" />
    </svg>
  ),
  x: (
    <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
      <line x1="18" y1="6" x2="6" y2="18" /><line x1="6" y1="6" x2="18" y2="18" />
    </svg>
  ),
};

function useTheme() {
  const [theme, setTheme] = useState<string>(
    () => localStorage.getItem("theme") ?? "light",
  );
  useEffect(() => {
    document.documentElement.dataset.theme = theme;
    localStorage.setItem("theme", theme);
  }, [theme]);
  return { theme, toggle: () => setTheme((t) => (t === "dark" ? "light" : "dark")) };
}

function initials(fullName: string): string {
  return fullName
    .split(/\s+/)
    .slice(0, 2)
    .map((w) => w[0]?.toUpperCase() ?? "")
    .join("");
}

function Nav() {
  const { user, logout } = useAuth();
  const { theme, toggle } = useTheme();
  const [menuOpen, setMenuOpen] = useState(false);

  useEffect(() => {
    if (!menuOpen) return;
    const closeOnEscape = (event: KeyboardEvent) => {
      if (event.key === "Escape") setMenuOpen(false);
    };
    window.addEventListener("keydown", closeOnEscape);
    return () => window.removeEventListener("keydown", closeOnEscape);
  }, [menuOpen]);
  
  if (!user) return null;
  
  const closeMenu = () => setMenuOpen(false);
  
  return (
    <>
      <button className="mobile-menu-toggle" type="button" aria-label={menuOpen ? "Закрыть меню" : "Открыть меню"} aria-expanded={menuOpen} aria-controls="primary-navigation" onClick={() => setMenuOpen(!menuOpen)}>
        {menuOpen ? icon.x : icon.menu}
      </button>
      <div className={`mobile-overlay ${menuOpen ? 'active' : ''}`} onClick={closeMenu} />
      <aside id="primary-navigation" className={`sidebar ${menuOpen ? 'open' : ''}`}>
        <div className="brand">
          <span className="brand-mark"><BrandMark /></span><span className="brand-copy">Платформа обучения</span>
        </div>
        {user.role === "ADMIN" && (
          <>
            <NavLink to="/admin/courses" onClick={closeMenu}>{icon.book} Курсы</NavLink>
            <NavLink to="/admin/users" onClick={closeMenu}>{icon.users} Пользователи</NavLink>
            <NavLink to="/admin/topics" onClick={closeMenu}>{icon.tag} Темы ДЗ</NavLink>
            <NavLink to="/admin/task-bank" onClick={closeMenu}>{icon.clipboard} Банк заданий</NavLink>
            <NavLink to="/admin/stats" onClick={closeMenu}>{icon.chart} Статистика</NavLink>
            <NavLink to="/admin/release-notes" onClick={closeMenu}>{icon.notes} Патчноут</NavLink>
            <a href="/grafana/d/egepolis-infra/" target="_blank" rel="noopener noreferrer" onClick={closeMenu}>
              {icon.chart} Мониторинг
            </a>
          </>
        )}
        {user.role === "CURATOR" && (
          <NavLink to="/curator/assignments" onClick={closeMenu}>{icon.clipboard} Проверка заданий</NavLink>
        )}
        {user.role === "STUDENT" && (
          <>
            <NavLink to="/student/courses" onClick={closeMenu}>{icon.book} Мои курсы</NavLink>
            <NavLink to="/student/assignments" onClick={closeMenu}>{icon.clipboard} Домашние задания</NavLink>
            <NavLink to="/student/task-bank" onClick={closeMenu}>{icon.tag} Банк заданий</NavLink>
            <NavLink to="/student/stats" onClick={closeMenu}>{icon.chart} Успеваемость</NavLink>
          </>
        )}
        {user.role === "PARENT" && <NavLink to="/parent" onClick={closeMenu}>{icon.heart} Мои дети</NavLink>}
        <div className="spacer" />
        <NavLink to="/change-password" onClick={closeMenu}>{icon.key} Сменить пароль</NavLink>
        <button className="theme-toggle" onClick={toggle}>
          {theme === "dark" ? icon.sun : icon.moon}
          {theme === "dark" ? "Светлая тема" : "Тёмная тема"}
        </button>
        <div className="user-box">
          <div className="avatar">{initials(user.fullName)}</div>
          <div className="info">
            <div className="name">{user.fullName}</div>
            <div className="role">{ROLE_LABELS[user.role]}</div>
            <button className="secondary small" onClick={logout}>Выйти</button>
          </div>
        </div>
      </aside>
    </>
  );
}

export default function App() {
  const { user, loading } = useAuth();

  if (loading) return <div className="app-loading muted">Загрузка…</div>;

  if (!user) {
    return (
      <Routes>
        <Route path="/login" element={<LoginPage />} />
        <Route path="*" element={<Navigate to="/login" replace />} />
      </Routes>
    );
  }

  const home = HOME_BY_ROLE[user.role] ?? "/login";

  return (
    <div className="layout">
      <Nav />
      <main className="content">
        <Routes>
          <Route path="/change-password" element={<ChangePassword />} />
          {user.role === "ADMIN" && (
            <>
              <Route path="/admin/users" element={<AdminUsers />} />
              <Route path="/admin/students/:id" element={<AdminStudentDetail />} />
              <Route path="/admin/curators/:id" element={<AdminCuratorDetail />} />
              <Route path="/admin/parents/:id" element={<AdminParentDetail />} />
              <Route path="/admin/courses" element={<AdminCourses />} />
              <Route path="/admin/courses/:id" element={<AdminCourseDetail />} />
              <Route path="/admin/courses/:id/homeworks/new" element={<AdminHomeworkNew />} />
              <Route path="/admin/courses/:id/homeworks/:homeworkId/edit" element={<AdminHomeworkNew />} />
              <Route path="/admin/topics" element={<AdminTopics />} />
              <Route path="/admin/task-bank" element={<AdminTaskBank />} />
              <Route path="/admin/stats" element={<AdminStats />} />
              <Route path="/admin/release-notes" element={<AdminReleaseNotes />} />
            </>
          )}
          {user.role === "CURATOR" && (
            <>
              <Route path="/curator/assignments" element={<CuratorAssignments />} />
              <Route path="/curator/submissions/:id" element={<CuratorSubmission />} />
              <Route path="/curator/controls/:id" element={<CuratorControl />} />
            </>
          )}
          {user.role === "STUDENT" && (
            <>
              <Route path="/student/courses" element={<StudentCourses />} />
              <Route path="/student/courses/:id" element={<StudentCourseDetail />} />
              <Route path="/student/assignments" element={<StudentAssignments />} />
              <Route path="/student/assignments/:id/test" element={<StudentTest />} />
              <Route path="/student/task-bank" element={<StudentTaskBank />} />
              <Route path="/student/task-bank/:id" element={<StudentBankTask />} />
              <Route path="/student/stats" element={<StudentStats />} />
            </>
          )}
          {user.role === "PARENT" && <Route path="/parent" element={<ParentHome />} />}
          <Route path="*" element={<Navigate to={home} replace />} />
        </Routes>
      </main>
    </div>
  );
}

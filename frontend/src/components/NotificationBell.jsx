import { useCallback, useEffect, useRef, useState } from "react";
import "../styles/notifications.css";

const API = (import.meta.env.VITE_API_URL || "http://localhost:8080").replace(/\/+$/, "");

function getStoredItem(key) {
  const persisted = localStorage.getItem(key);
  if (persisted !== null) return persisted;
  return sessionStorage.getItem(key);
}

function formatNotifDate(value) {
  if (!value) return "";
  try {
    return new Date(value).toLocaleString("es-AR", {
      day: "2-digit",
      month: "2-digit",
      hour: "2-digit",
      minute: "2-digit"
    });
  } catch {
    return "";
  }
}

export default function NotificationBell({ align = "right" }) {
  const [open, setOpen] = useState(false);
  const [unreadCount, setUnreadCount] = useState(0);
  const [items, setItems] = useState([]);
  const [loading, setLoading] = useState(false);
  const wrapperRef = useRef(null);

  const fetchUnread = useCallback(async () => {
    const token = getStoredItem("authToken");
    if (!token) {
      setUnreadCount(0);
      return;
    }
    try {
      const res = await fetch(`${API}/notificaciones/mis/no-leidas`, {
        headers: { Authorization: `Bearer ${token}` }
      });
      if (!res.ok) return;
      const count = await res.json();
      setUnreadCount(typeof count === "number" ? count : 0);
    } catch {
      // Silencioso en polling
    }
  }, []);

  const fetchNotifications = useCallback(async () => {
    const token = getStoredItem("authToken");
    if (!token) return;
    try {
      setLoading(true);
      const res = await fetch(`${API}/notificaciones/mis`, {
        headers: { Authorization: `Bearer ${token}`, Accept: "application/json" }
      });
      if (!res.ok) return;
      const data = await res.json();
      setItems(Array.isArray(data) ? data : []);
    } catch (err) {
      console.error("Error cargando notificaciones:", err);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    fetchUnread();
    const interval = setInterval(fetchUnread, 30000);
    return () => clearInterval(interval);
  }, [fetchUnread]);

  useEffect(() => {
    function handleClickOutside(e) {
      if (wrapperRef.current && !wrapperRef.current.contains(e.target)) {
        setOpen(false);
      }
    }
    document.addEventListener("mousedown", handleClickOutside);
    return () => document.removeEventListener("mousedown", handleClickOutside);
  }, []);

  const toggleOpen = () => {
    const next = !open;
    setOpen(next);
    if (next) {
      fetchNotifications();
      fetchUnread();
    }
  };

  const handleMarkRead = async (idNotificacion) => {
    const token = getStoredItem("authToken");
    if (!token) return;
    try {
      const res = await fetch(`${API}/notificaciones/marcar-leida/${idNotificacion}`, {
        method: "PUT",
        headers: { Authorization: `Bearer ${token}` }
      });
      if (!res.ok) return;
      setItems((prev) =>
        prev.map((n) => (n.idNotificacion === idNotificacion ? { ...n, leida: true } : n))
      );
      setUnreadCount((prev) => Math.max(0, prev - 1));
    } catch (err) {
      console.error("Error marcando notificación:", err);
    }
  };

  const handleMarkAllRead = async () => {
    const token = getStoredItem("authToken");
    if (!token) return;
    try {
      const res = await fetch(`${API}/notificaciones/mis/marcar-todas-leidas`, {
        method: "PUT",
        headers: { Authorization: `Bearer ${token}` }
      });
      if (!res.ok) return;
      setItems((prev) => prev.map((n) => ({ ...n, leida: true })));
      setUnreadCount(0);
    } catch (err) {
      console.error("Error marcando todas las notificaciones:", err);
    }
  };

  return (
    <div className="notif-wrapper" ref={wrapperRef}>
      <button
        type="button"
        className="notif-bell-btn"
        onClick={toggleOpen}
        aria-label={`Notificaciones (${unreadCount} sin leer)`}
        aria-expanded={open}
      >
        <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
          <path d="M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9" />
          <path d="M13.73 21a2 2 0 0 1-3.46 0" />
        </svg>
        {unreadCount > 0 && (
          <span className="notif-badge">{unreadCount > 99 ? "99+" : unreadCount}</span>
        )}
      </button>

      {open && (
        <div className={`notif-dropdown notif-dropdown--${align}`}>
          <div className="notif-dropdown__head">
            <strong>Notificaciones</strong>
            {unreadCount > 0 && (
              <button type="button" className="notif-mark-all" onClick={handleMarkAllRead}>
                Marcar todas leídas
              </button>
            )}
          </div>
          <div className="notif-dropdown__body">
            {loading ? (
              <p className="notif-empty">Cargando…</p>
            ) : items.length === 0 ? (
              <p className="notif-empty">No tenés notificaciones por el momento.</p>
            ) : (
              items.map((n) => (
                <div
                  key={n.idNotificacion}
                  className={`notif-item ${n.leida ? "is-read" : "is-unread"}`}
                  onClick={() => !n.leida && handleMarkRead(n.idNotificacion)}
                >
                  <p className="notif-item__msg">{n.mensaje}</p>
                  <div className="notif-item__meta">
                    <span>{formatNotifDate(n.fecha)}</span>
                    {!n.leida && <span className="notif-dot" title="Sin leer" />}
                  </div>
                </div>
              ))
            )}
          </div>
        </div>
      )}
    </div>
  );
}

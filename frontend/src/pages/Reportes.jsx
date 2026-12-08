import { useCallback, useEffect, useState } from "react";
import "../styles/reportes.css";

const API = (import.meta.env.VITE_API_URL || "http://localhost:8080").replace(/\/+$/, "");

function getStoredItem(key) {
  const persisted = localStorage.getItem(key);
  if (persisted !== null) return persisted;
  return sessionStorage.getItem(key);
}

function BarList({ title, items, emptyText = "Sin datos registrados." }) {
  const list = Array.isArray(items) ? items : [];
  const max = list.reduce((acc, item) => Math.max(acc, item.count || 0), 0) || 1;

  return (
    <div className="rep-panel">
      <h2 className="rep-panel__title">{title}</h2>
      {list.length === 0 ? (
        <p className="rep-empty">{emptyText}</p>
      ) : (
        <div className="rep-bars">
          {list.map((item) => {
            const pct = Math.round(((item.count || 0) / max) * 100);
            return (
              <div key={item.label} className="rep-bar-row">
                <div className="rep-bar-row__head">
                  <span>{item.label}</span>
                  <strong>{item.count}</strong>
                </div>
                <div className="rep-bar-track">
                  <div className="rep-bar-fill" style={{ width: `${pct}%` }} />
                </div>
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
}

export default function Reportes() {
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  const storedUser = getStoredItem("userInfo");
  let user = null;
  try {
    user = storedUser ? JSON.parse(storedUser) : null;
  } catch {
    user = null;
  }
  const isAdmin = user?.rol === "ADMINISTRADOR";

  const loadResumen = useCallback(async () => {
    const token = getStoredItem("authToken");
    if (!token) {
      setError("Debes iniciar sesión como administrador.");
      setLoading(false);
      return;
    }

    try {
      setLoading(true);
      setError("");
      const res = await fetch(`${API}/reportes/resumen`, {
        headers: {
          Authorization: `Bearer ${token}`,
          Accept: "application/json"
        }
      });
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
      const json = await res.json();
      setData(json);
    } catch (err) {
      setError(err.message || "No se pudieron cargar los reportes.");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    if (isAdmin) {
      loadResumen();
    } else {
      setLoading(false);
    }
  }, [isAdmin, loadResumen]);

  const handleExportCsv = () => {
    if (!data) return;
    const rows = [
      ["Sección", "Indicador", "Valor"],
      ["Resumen", "Total Pasantías", data.totalPasantias],
      ["Resumen", "Pasantías Publicadas", data.pasantiasPublicadas],
      ["Resumen", "Pasantías Finalizadas", data.pasantiasFinalizadas],
      ["Resumen", "Total Postulaciones", data.totalPostulaciones],
      ["Resumen", "Postulaciones - Postulado", data.postulacionesPostulado],
      ["Resumen", "Postulaciones - Aceptado", data.postulacionesAceptado],
      ["Resumen", "Postulaciones - Rechazado", data.postulacionesRechazado],
      ["Resumen", "Postulaciones - Finalizada", data.postulacionesFinalizada],
      ["Resumen", "Empresas Activas", data.empresasActivas],
      ["Resumen", "Total Empresas", data.totalEmpresas],
      ["Resumen", "Estudiantes Activos", data.totalEstudiantes],
      ...(data.pasantiasPorCarrera || []).map((i) => ["Pasantías por Carrera", i.label, i.count]),
      ...(data.pasantiasPorModalidad || []).map((i) => ["Pasantías por Modalidad", i.label, i.count]),
      ...(data.topEmpresas || []).map((i) => ["Top Empresas", i.label, i.count])
    ];

    const csvContent = rows
      .map((r) => r.map((cell) => `"${String(cell ?? "").replaceAll('"', '""')}"`).join(","))
      .join("\n");

    const blob = new Blob(["\uFEFF" + csvContent], { type: "text/csv;charset=utf-8;" });
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = `reporte_utn_conecta_${new Date().toISOString().split("T")[0]}.csv`;
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    URL.revokeObjectURL(url);
  };

  if (!isAdmin) {
    return (
      <section className="reportes-page">
        <div className="container" style={{ padding: "3rem 1rem", textAlign: "center" }}>
          <h2>Acceso denegado</h2>
          <p className="muted">Solo los administradores pueden acceder a los reportes institucionales.</p>
        </div>
      </section>
    );
  }

  return (
    <section className="reportes-page">
      <div className="container reportes-wrap">
        <header className="section-head reportes-head">
          <div>
            <p className="section-head__eyebrow">Panel institucional</p>
            <h1>Reportes y Estadísticas</h1>
            <p className="muted">
              Indicadores clave de convocatorias, postulaciones, empresas y estudiantes en UTN Conecta.
            </p>
          </div>
          <div className="reportes-actions">
            <button type="button" className="btn btn-outline sm" onClick={loadResumen} disabled={loading}>
              {loading ? "Actualizando..." : "Actualizar"}
            </button>
            <button type="button" className="btn btn-primary sm" onClick={handleExportCsv} disabled={!data || loading}>
              Exportar CSV
            </button>
          </div>
        </header>

        {error && (
          <div className="emp-alert error" style={{ marginBottom: "1rem" }}>
            Error al cargar reportes: {error}
          </div>
        )}

        {loading && <div className="rep-loading">Generando métricas del sistema…</div>}

        {!loading && data && (
          <>
            <div className="rep-kpi-grid">
              <article className="rep-kpi-card">
                <span className="rep-kpi-label">Pasantías Totales</span>
                <strong className="rep-kpi-value">{data.totalPasantias}</strong>
                <span className="rep-kpi-sub">
                  {data.pasantiasPublicadas} publicadas · {data.pasantiasFinalizadas} finalizadas
                </span>
              </article>

              <article className="rep-kpi-card">
                <span className="rep-kpi-label">Postulaciones</span>
                <strong className="rep-kpi-value">{data.totalPostulaciones}</strong>
                <span className="rep-kpi-sub">
                  {data.postulacionesAceptado} aceptadas · {data.postulacionesPostulado} en curso
                </span>
              </article>

              <article className="rep-kpi-card">
                <span className="rep-kpi-label">Empresas Vinculadas</span>
                <strong className="rep-kpi-value">{data.empresasActivas}</strong>
                <span className="rep-kpi-sub">de {data.totalEmpresas} registradas</span>
              </article>

              <article className="rep-kpi-card">
                <span className="rep-kpi-label">Estudiantes Activos</span>
                <strong className="rep-kpi-value">{data.totalEstudiantes}</strong>
                <span className="rep-kpi-sub">registrados en la plataforma</span>
              </article>
            </div>

            <div className="rep-panels-grid">
              <BarList
                title="Postulaciones por Estado"
                items={[
                  { label: "Postulado", count: data.postulacionesPostulado },
                  { label: "Aceptado", count: data.postulacionesAceptado },
                  { label: "Rechazado", count: data.postulacionesRechazado },
                  { label: "Finalizada", count: data.postulacionesFinalizada }
                ]}
              />

              <BarList
                title="Pasantías por Modalidad"
                items={data.pasantiasPorModalidad}
              />

              <BarList
                title="Pasantías por Carrera"
                items={data.pasantiasPorCarrera}
              />

              <BarList
                title="Empresas con más Pasantías"
                items={data.topEmpresas}
              />
            </div>
          </>
        )}
      </div>
    </section>
  );
}

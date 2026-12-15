import { useEffect, useMemo, useState, useCallback } from "react";
import { useParams, useNavigate } from "react-router-dom";
import "../styles/pasantias.css";

const API = (import.meta.env.VITE_API_URL || "http://localhost:8080").replace(/\/+$/, "");

function getStoredItem(key) {
  const persisted = localStorage.getItem(key);
  if (persisted !== null) return persisted;
  return sessionStorage.getItem(key);
}

export default function PostulacionDetalle() {
  const { pasantiaId } = useParams();
  const navigate = useNavigate();
  const [postulaciones, setPostulaciones] = useState([]);
  const [pasantia, setPasantia] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [search, setSearch] = useState("");
  const [estadoFilter, setEstadoFilter] = useState("todas");

  // Actions modal state
  const [modalOpen, setModalOpen] = useState(false);
  const [actionType, setActionType] = useState(null); // 'ACEPTADO' | 'RECHAZADO' | 'FINALIZADA'
  const [selectedPostulacionId, setSelectedPostulacionId] = useState(null);
  const [actionForm, setActionForm] = useState({ observaciones: "", fechaInicioContrato: "", duracionMeses: "" });
  const [actionSubmitting, setActionSubmitting] = useState(false);
  const [actionError, setActionError] = useState("");
  const [toasts, setToasts] = useState([]);

  const pushToast = useCallback((message, type = "success") => {
    const toastId = crypto.randomUUID();
    setToasts(curr => [...curr, { id: toastId, message, type }]);
    setTimeout(() => setToasts(curr => curr.filter(t => t.id !== toastId)), 4500);
  }, []);

  const closeToast = (id) => setToasts(curr => curr.filter(t => t.id !== id));

  const storedUserInfo = getStoredItem("userInfo");
  const userInfo = storedUserInfo ? JSON.parse(storedUserInfo) : null;
  const isAuthorized = userInfo?.rol === "EMPRESA" || userInfo?.rol === "ADMINISTRADOR";

  const tomorrowStr = useMemo(() => {
    const d = new Date();
    d.setDate(d.getDate() + 1);
    return d.toISOString().split("T")[0];
  }, []);

  useEffect(() => {
    if (!isAuthorized || !pasantiaId) {
      setLoading(false);
      return;
    }

    async function load() {
      try {
        setLoading(true);
        setError("");
        const token = getStoredItem("authToken");
        
        const headers = {
          Accept: "application/json;charset=UTF-8",
          "Content-Type": "application/json;charset=UTF-8"
        };
        
        if (token) {
          headers.Authorization = `Bearer ${token}`;
        }

        // Fetch pasantia details and postulaciones in parallel
        const [resPostulaciones, resPasantia] = await Promise.all([
          fetch(`${API}/postulaciones/pasantia/${pasantiaId}`, { headers }),
          fetch(`${API}/pasantias/${pasantiaId}`, { headers })
        ]);

        if (resPasantia.ok) {
          const textPasantia = await resPasantia.text();
          setPasantia(JSON.parse(textPasantia));
        }

        if (!resPostulaciones.ok) {
          throw new Error(`HTTP ${resPostulaciones.status}`);
        }

        const textPostulaciones = await resPostulaciones.text();
        const dataPostulaciones = JSON.parse(textPostulaciones);
        
        if (dataPostulaciones.codigo === 0 && dataPostulaciones.data && Array.isArray(dataPostulaciones.data)) {
          setPostulaciones(dataPostulaciones.data);
        } else {
          setPostulaciones([]);
        }
      } catch (err) {
        setError(err.message || "No se pudieron cargar las postulaciones.");
      } finally {
        setLoading(false);
      }
    }

    load();
  }, [pasantiaId, isAuthorized]);

  const handleDownloadCv = async (cvId, nombreArchivo) => {
    const token = getStoredItem("authToken");
    if (!token || !cvId) return;
    try {
      const res = await fetch(`${API}/cvs/descargarCV/${cvId}`, {
        headers: { Authorization: `Bearer ${token}` }
      });
      if (!res.ok) {
        throw new Error(`No se pudo descargar el CV (HTTP ${res.status})`);
      }
      const blob = await res.blob();
      const url = URL.createObjectURL(blob);
      const a = document.createElement("a");
      a.href = url;
      a.download = nombreArchivo || `cv-${cvId}.pdf`;
      document.body.appendChild(a);
      a.click();
      a.remove();
      URL.revokeObjectURL(url);
    } catch (err) {
      pushToast(err.message || "Error al descargar el CV", "error");
    }
  };

  const handleAction = async (e) => {
    e.preventDefault();
    setActionError("");

    if ((actionType === "ACEPTADO" || actionType === "RECHAZADO") && (!actionForm.observaciones || actionForm.observaciones.trim() === "")) {
      setActionError("Las observaciones son obligatorias.");
      return;
    }
    if (actionType === "ACEPTADO" || actionType === "FINALIZADA") {
      if (!actionForm.fechaInicioContrato || !actionForm.duracionMeses) {
        setActionError("La fecha de inicio de contrato y la duración en meses son obligatorias.");
        return;
      }
      const meses = parseInt(actionForm.duracionMeses, 10);
      if (Number.isNaN(meses) || meses < 1 || meses > 24) {
        setActionError("La duración debe estar entre 1 y 24 meses.");
        return;
      }
    }

    try {
      setActionSubmitting(true);
      const token = getStoredItem("authToken");
      const url = actionType === "FINALIZADA"
        ? `${API}/postulaciones/${selectedPostulacionId}/estado`
        : `${API}/postulaciones/${selectedPostulacionId}/decision`;
        
      const payload = {
        estado: actionType,
        observaciones: actionForm.observaciones || null,
        fechaInicioContrato: actionForm.fechaInicioContrato || null,
        duracionMeses: actionForm.duracionMeses ? parseInt(actionForm.duracionMeses, 10) : null
      };

      const res = await fetch(url, {
        method: "PUT",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${token}`
        },
        body: JSON.stringify(payload)
      });

      const data = await res.json();
      if (res.ok && data.codigo === 0) {
        pushToast(`Postulación ${actionType.toLowerCase()} exitosamente.`, "success");
        setModalOpen(false);
        setPostulaciones(curr => curr.map(p => p.idPostulacion === selectedPostulacionId ? {
          ...p,
          estado: actionType,
          observaciones: payload.observaciones || p.observaciones,
          fechaInicioContrato: payload.fechaInicioContrato || p.fechaInicioContrato,
          duracionMeses: payload.duracionMeses || p.duracionMeses
        } : p));
        if (actionType === "FINALIZADA") {
          setPasantia(curr => curr ? { ...curr, estado: "FINALIZADA" } : curr);
        }
      } else {
        setActionError(data.mensaje || "Error al actualizar postulación");
      }
    } catch (err) {
      setActionError(err.message || "Error de red");
    } finally {
      setActionSubmitting(false);
    }
  };

  const openActionModal = (id, type) => {
    setSelectedPostulacionId(id);
    setActionType(type);
    setActionForm({ observaciones: "", fechaInicioContrato: "", duracionMeses: "" });
    setActionError("");
    setModalOpen(true);
  };

  const estadosDisponibles = useMemo(() => {
    const set = new Set(
      postulaciones
        .map((p) => (p.estado || "").trim())
        .filter(Boolean)
    );
    return ["todas", ...Array.from(set)];
  }, [postulaciones]);

  const filteredPostulaciones = useMemo(() => {
    const term = search.toLowerCase().trim();
    return postulaciones
      .filter((p) => {
        const matchEstado = estadoFilter === "todas" || (p.estado || "").trim() === estadoFilter;
        const matchTerm =
          term === "" ||
          [p.nombreEstudiante, p.apellidoEstudiante, p.dniEstudiante, p.legajoEstudiante]
            .filter(Boolean)
            .some((value) => String(value).toLowerCase().includes(term));
        return matchEstado && matchTerm;
      })
      .sort((a, b) => {
        const fechaA = a.fechaPostulacion ? new Date(a.fechaPostulacion).getTime() : 0;
        const fechaB = b.fechaPostulacion ? new Date(b.fechaPostulacion).getTime() : 0;
        return fechaB - fechaA;
      });
  }, [postulaciones, search, estadoFilter]);

  if (!isAuthorized) {
    return (
      <section className="pasantias-page">
        <div className="container">
          <div className="job-card" style={{ padding: "1.5rem", textAlign: "center" }}>
            <h2 style={{ marginBottom: "8px" }}>Acceso restringido</h2>
            <p className="muted" style={{ marginBottom: "16px" }}>
              Solo administradores o empresas pueden ver las postulaciones.
            </p>
            <button className="btn btn-primary" onClick={() => navigate("/pasantias")}>
              Volver a pasantías
            </button>
          </div>
        </div>
      </section>
    );
  }

  if (loading) {
    return (
      <section className="pasantias-page">
        <div className="container">
          <div className="job-card" style={{ padding: "1.5rem" }}>
            <p className="muted">Cargando postulaciones...</p>
          </div>
        </div>
      </section>
    );
  }

  if (error) {
    return (
      <section className="pasantias-page">
        <div className="container">
          <div className="emp-alert error">
            {error}
            <button className="link" onClick={() => navigate("/pasantias")}>
              Volver a pasantías
            </button>
          </div>
        </div>
      </section>
    );
  }

  const getEstadoBadgeClass = (estado) => {
    const estadoLower = estado?.toLowerCase() || "";
    if (estadoLower === "postulado") return "badge warning";
    if (estadoLower === "aceptado" || estadoLower === "publicada") return "badge success";
    if (estadoLower === "rechazado") return "badge danger";
    if (estadoLower === "finalizada") return "badge";
    return "badge";
  };

  const formatDate = (value) => {
    if (!value) return "No informado";
    const date = new Date(value);
    if (Number.isNaN(date.getTime())) return "No informado";
    return date.toLocaleDateString();
  };

  return (
    <section className="pasantias-page">
      <div className="container">
        <header style={{ margin: "28px 0 2rem" }}>
          <button 
            className="back-link" 
            onClick={() => navigate(`/pasantias/${pasantiaId}`)}
            style={{ marginBottom: "1rem" }}
          >
            <span aria-hidden="true">&#8592;</span> Volver a Pasantía
          </button>
          <h1>Postulaciones</h1>
          {pasantia && (
            <p className="muted">
              {pasantia.titulo} · {postulaciones.length} {postulaciones.length === 1 ? "postulación" : "postulaciones"}
            </p>
          )}
        </header>

        <div className="postulaciones-toolbar">
          <div className="postulaciones-summary">
            <div className="summary-card">
              <div className="summary-label">Total</div>
              <div className="summary-value">{postulaciones.length}</div>
            </div>
            <div className="summary-card">
              <div className="summary-label">Mostrando</div>
              <div className="summary-value">{filteredPostulaciones.length}</div>
            </div>
            {pasantia?.estado && (
              <div className="summary-card">
                <div className="summary-label">Estado de pasantía</div>
                <span className={getEstadoBadgeClass(pasantia.estado)}>{pasantia.estado}</span>
              </div>
            )}
          </div>

          <div className="postulaciones-filters">
            <input
              type="search"
              className="filter-input"
              placeholder="Buscar por nombre, DNI o legajo..."
              value={search}
              onChange={(e) => setSearch(e.target.value)}
            />
            <select
              className="filter-input"
              value={estadoFilter}
              onChange={(e) => setEstadoFilter(e.target.value)}
            >
              {estadosDisponibles.map((estado) => (
                <option key={estado} value={estado}>
                  {estado === "todas" ? "Todos los estados" : estado}
                </option>
              ))}
            </select>
          </div>
        </div>

        {pasantia && (
          <div className="job-card" style={{ padding: "1.5rem", marginBottom: "1.5rem" }}>
            <div className="pasantia-head">
              <div>
                <p className="muted" style={{ marginBottom: "6px" }}>Pasantía</p>
                <h2 style={{ fontSize: "1.1rem", margin: 0 }}>{pasantia.titulo}</h2>
              </div>
              {pasantia.estado && (
                <span className={getEstadoBadgeClass(pasantia.estado)}>{pasantia.estado}</span>
              )}
            </div>
            <dl className="pasantia-grid">
              {pasantia.empresa?.nombre && (
                <>
                  <dt>Empresa</dt>
                  <dd>{pasantia.empresa.nombre}</dd>
                </>
              )}
              {pasantia.ciudad && (
                <>
                  <dt>Ciudad</dt>
                  <dd>{pasantia.ciudad}</dd>
                </>
              )}
              {pasantia.modalidad && (
                <>
                  <dt>Modalidad</dt>
                  <dd>{pasantia.modalidad}</dd>
                </>
              )}
            </dl>
          </div>
        )}

        {filteredPostulaciones.length === 0 ? (
          <div className="job-card" style={{ padding: "2rem", textAlign: "center" }}>
            <p style={{ marginBottom: "0.3rem" }}>
              {postulaciones.length === 0
                ? "No hay postulaciones para esta pasantía."
                : "No se encontraron postulaciones con ese filtro."}
            </p>
            {postulaciones.length > 0 && (
              <button className="btn btn-outline sm" onClick={() => { setSearch(""); setEstadoFilter("todas"); }}>
                Limpiar filtros
              </button>
            )}
          </div>
        ) : (
          <div className="postulaciones-grid">
            {filteredPostulaciones.map((postulacion) => (
              <article key={postulacion.idPostulacion} className="postulacion-card">
                <div className="postulacion-card__head">
                  <div>
                    <h3 className="postulacion-card__title">
                      {postulacion.nombreEstudiante} {postulacion.apellidoEstudiante}
                    </h3>
                    <p className="muted">Postulación #{postulacion.idPostulacion}</p>
                  </div>
                  <span className={getEstadoBadgeClass(postulacion.estado)}>
                    {postulacion.estado || "Sin estado"}
                  </span>
                </div>

                <div className="postulacion-card__grid">
                  <section>
                    <h4>Datos de la postulación</h4>
                    <dl>
                      <dt>Fecha de postulación</dt>
                      <dd>{formatDate(postulacion.fechaPostulacion)}</dd>
                      {postulacion.fechaInicioContrato && (
                        <>
                          <dt>Fecha de inicio</dt>
                          <dd>{formatDate(postulacion.fechaInicioContrato)}</dd>
                        </>
                      )}
                      {postulacion.duracionMeses && (
                        <>
                          <dt>Duración</dt>
                          <dd>{postulacion.duracionMeses} meses</dd>
                        </>
                      )}
                      {postulacion.observaciones && (
                        <>
                          <dt>Observaciones</dt>
                          <dd style={{ whiteSpace: "pre-wrap" }}>{postulacion.observaciones}</dd>
                        </>
                      )}
                      <dt>Currículum</dt>
                      <dd>
                        {postulacion.idCv ? (
                          <button
                            type="button"
                            className="btn btn-outline sm"
                            onClick={() => handleDownloadCv(postulacion.idCv, postulacion.nombreArchivoCv)}
                          >
                            Descargar CV ({postulacion.nombreArchivoCv || `CV #${postulacion.idCv}`})
                          </button>
                        ) : (
                          <span className="muted">Sin CV adjunto</span>
                        )}
                      </dd>
                    </dl>
                  </section>

                  <section>
                    <h4>Datos del estudiante</h4>
                    <dl>
                      {postulacion.emailEstudiante && (
                        <>
                          <dt>Email</dt>
                          <dd><a href={`mailto:${postulacion.emailEstudiante}`}>{postulacion.emailEstudiante}</a></dd>
                        </>
                      )}
                      {postulacion.telefonoEstudiante && (
                        <>
                          <dt>Teléfono celular</dt>
                          <dd><a href={`tel:${postulacion.telefonoEstudiante}`}>{postulacion.telefonoEstudiante}</a></dd>
                        </>
                      )}
                      {postulacion.telefonoFijoEstudiante && (
                        <>
                          <dt>Teléfono fijo</dt>
                          <dd>{postulacion.telefonoFijoEstudiante}</dd>
                        </>
                      )}
                      {postulacion.dniEstudiante && (
                        <>
                          <dt>DNI</dt>
                          <dd>{postulacion.dniEstudiante}</dd>
                        </>
                      )}
                      {postulacion.legajoEstudiante && (
                        <>
                          <dt>Legajo</dt>
                          <dd>{postulacion.legajoEstudiante}</dd>
                        </>
                      )}
                      {postulacion.especialidadEstudiante && (
                        <>
                          <dt>Especialidad</dt>
                          <dd>{postulacion.especialidadEstudiante}</dd>
                        </>
                      )}
                      {(postulacion.calleEstudiante || postulacion.nroCalleEstudiante) && (
                        <>
                          <dt>Dirección</dt>
                          <dd>
                            {postulacion.calleEstudiante} {postulacion.nroCalleEstudiante}
                            {postulacion.barrioEstudiante && `, ${postulacion.barrioEstudiante}`}
                            {postulacion.localidadEstudiante && `, ${postulacion.localidadEstudiante}`}
                            {postulacion.provinciaEstudiante && `, ${postulacion.provinciaEstudiante}`}
                          </dd>
                        </>
                      )}
                    </dl>
                  </section>
                </div>
                {userInfo?.rol === "EMPRESA" && postulacion.estado === "POSTULADO" && (
                  <div style={{ padding: "1rem", borderTop: "1px solid #e2e8f0", display: "flex", gap: "1rem", justifyContent: "flex-end" }}>
                    <button className="btn outline" onClick={() => openActionModal(postulacion.idPostulacion, "RECHAZADO")} style={{ borderColor: "#ef4444", color: "#ef4444" }}>Rechazar</button>
                    <button className="btn" onClick={() => openActionModal(postulacion.idPostulacion, "ACEPTADO")} style={{ backgroundColor: "#22c55e" }}>Aceptar</button>
                  </div>
                )}
                {userInfo?.rol === "EMPRESA" && postulacion.estado === "ACEPTADO" && (
                  <div style={{ padding: "1rem", borderTop: "1px solid #e2e8f0", display: "flex", gap: "1rem", justifyContent: "flex-end" }}>
                    <button className="btn" onClick={() => openActionModal(postulacion.idPostulacion, "FINALIZADA")} style={{ backgroundColor: "#3b82f6" }}>Finalizar Pasantía</button>
                  </div>
                )}
              </article>
            ))}
          </div>
        )}
      </div>

      {modalOpen && (
        <div className="modal-overlay" style={{ position: "fixed", inset: 0, background: "rgba(0,0,0,0.5)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1000 }}>
          <div className="modal" style={{ background: "white", padding: "2rem", borderRadius: "8px", width: "100%", maxWidth: "400px" }}>
            <h3 style={{ marginTop: 0, marginBottom: "1rem" }}>
              {actionType === "ACEPTADO" ? "Aceptar Postulación" : actionType === "RECHAZADO" ? "Rechazar Postulación" : "Finalizar Pasantía"}
            </h3>
            {actionError && <div className="alert error" style={{ marginBottom: "1rem", color: "red" }}>{actionError}</div>}
            <form onSubmit={handleAction}>
              {(actionType === "ACEPTADO" || actionType === "RECHAZADO") && (
                <div style={{ marginBottom: "1rem" }}>
                  <label style={{ display: "block", marginBottom: "0.5rem" }}>Mensaje / Observaciones (Obligatorio)</label>
                  <textarea 
                    value={actionForm.observaciones}
                    onChange={e => setActionForm(curr => ({ ...curr, observaciones: e.target.value }))}
                    style={{ width: "100%", padding: "0.5rem", borderRadius: "4px", border: "1px solid #ccc", minHeight: "80px" }}
                    required
                  />
                </div>
              )}
              {(actionType === "ACEPTADO" || actionType === "FINALIZADA") && (
                <>
                  <div style={{ marginBottom: "1rem" }}>
                    <label style={{ display: "block", marginBottom: "0.5rem" }}>Fecha Inicio de Contrato</label>
                    <input 
                      type="date"
                      min={tomorrowStr}
                      value={actionForm.fechaInicioContrato}
                      onChange={e => setActionForm(curr => ({ ...curr, fechaInicioContrato: e.target.value }))}
                      style={{ width: "100%", padding: "0.5rem", borderRadius: "4px", border: "1px solid #ccc" }}
                      required
                    />
                  </div>
                  <div style={{ marginBottom: "1rem" }}>
                    <label style={{ display: "block", marginBottom: "0.5rem" }}>Duración (meses)</label>
                    <input 
                      type="number"
                      min="1"
                      max="24"
                      value={actionForm.duracionMeses}
                      onChange={e => setActionForm(curr => ({ ...curr, duracionMeses: e.target.value }))}
                      style={{ width: "100%", padding: "0.5rem", borderRadius: "4px", border: "1px solid #ccc" }}
                      required
                    />
                  </div>
                </>
              )}
              <div style={{ display: "flex", justifyContent: "flex-end", gap: "1rem" }}>
                <button type="button" className="btn outline" onClick={() => setModalOpen(false)} disabled={actionSubmitting}>Cancelar</button>
                <button type="submit" className="btn primary" disabled={actionSubmitting}>{actionSubmitting ? "Guardando..." : "Confirmar"}</button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Toast Notifications */}
      <div style={{ position: "fixed", top: "20px", right: "20px", zIndex: 10000, display: "flex", flexDirection: "column", gap: "0.5rem" }}>
        {toasts.map(toast => (
          <div key={toast.id} style={{ padding: "1rem 1.5rem", backgroundColor: toast.type === "error" ? "#dc3545" : "#28a745", color: "white", borderRadius: "4px", display: "flex", justifyContent: "space-between", gap: "1rem" }}>
            <span>{toast.message}</span>
            <button onClick={() => closeToast(toast.id)} style={{ background: "transparent", border: "none", color: "white", cursor: "pointer", padding: 0 }}>×</button>
          </div>
        ))}
      </div>
    </section>
  );
}

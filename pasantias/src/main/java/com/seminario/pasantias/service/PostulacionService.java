package com.seminario.pasantias.service;

import com.seminario.pasantias.dto.request.*;
import com.seminario.pasantias.dto.response.*;
import com.seminario.pasantias.entity.*;
import com.seminario.pasantias.persistence.PostulacionMapper;
import com.seminario.pasantias.persistence.EstudianteMapper;
import com.seminario.pasantias.persistence.PasantiaMapper;
import com.seminario.pasantias.persistence.EmpresaMapper;
import com.seminario.pasantias.persistence.CvMapper;
import com.seminario.pasantias.util.PostulacionMapperUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Service
@Transactional
public class PostulacionService {

    private static final String POSTULACION_NO_ENCONTRADA_PREFIX = "Postulación no encontrada con ID: ";
    private static final Logger log = LoggerFactory.getLogger(PostulacionService.class);

    private final PostulacionMapper postulacionMapper;
    private final EstudianteMapper estudianteMapper;
    private final PasantiaMapper pasantiaMapper;
    private final EmpresaMapper empresaMapper;
    private final PostulacionMapperUtil mapperUtil;
    private final UsuarioService usuarioService;
    private final NotificacionService notificacionService;
    private final CvMapper cvMapper;

    @Autowired
    public PostulacionService(
            PostulacionMapper postulacionMapper,
            EstudianteMapper estudianteMapper,
            PasantiaMapper pasantiaMapper,
            EmpresaMapper empresaMapper,
            PostulacionMapperUtil mapperUtil, 
            UsuarioService usuarioService,
            NotificacionService notificacionService,
            CvMapper cvMapper) {
        this.postulacionMapper = postulacionMapper;
        this.estudianteMapper = estudianteMapper;
        this.pasantiaMapper = pasantiaMapper;
        this.empresaMapper = empresaMapper;
        this.mapperUtil = mapperUtil;
        this.usuarioService = usuarioService;
        this.notificacionService = notificacionService;
        this.cvMapper = cvMapper;
    }

    /**
     * Crear una nueva postulación
     */
    public PostulacionResponseDTO crearPostulacion(PostulacionRequestDTO request) {
        // Validar que el estudiante existe
        Optional<Estudiante> estudianteOpt = estudianteMapper.findById(request.getIdEstudiante());
        log.debug("Buscar estudiante. idEstudiante={}, found={}", request.getIdEstudiante(), estudianteOpt.isPresent());
        if (estudianteOpt.isEmpty()) {
            throw new IllegalArgumentException("El estudiante con ID " + request.getIdEstudiante() + " no existe");
        }

        // Validar que la pasantía existe
        Optional<Pasantia> pasantiaOpt = pasantiaMapper.findById(request.getIdPasantia());
        if (pasantiaOpt.isEmpty()) {
            throw new IllegalArgumentException("La pasantía con ID " + request.getIdPasantia() + " no existe");
        }

        Pasantia pasantia = pasantiaOpt.get();
        Estudiante estudiante = estudianteOpt.get();
        log.debug("Pasantía para postulación. idPasantia={}, estado={}", pasantia.getIdPasantia(), pasantia.getEstado());

        // Validar ownership: si quien postula es ESTUDIANTE, solo puede postularse por sí mismo
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getName())) {
            Optional<Usuario> usuarioActualOpt = usuarioService.findByUsername(auth.getName());
            if (usuarioActualOpt.isPresent()) {
                Usuario usuarioActual = usuarioActualOpt.get();
                boolean esAdmin = usuarioActual.getRol() != null && "ADMINISTRADOR".equalsIgnoreCase(usuarioActual.getRol().getNombre());
                if (!esAdmin && (estudiante.getIdUsuario() == null || !estudiante.getIdUsuario().equals(usuarioActual.getIdUsuario()))) {
                    throw new SecurityException("No tienes permiso para postularte en nombre de otro estudiante");
                }
            }
        }

        // TS-05 Cross-Career Guard: el estudiante solo puede postular a pasantías de su carrera/especialidad
        // La especialidad del estudiante se compara con los nombres de carreras habilitadas para la pasantía.
        if (estudiante.getEspecialidad() != null && !estudiante.getEspecialidad().isBlank()) {
            List<Carrera> carrerasHabilitadas = pasantiaMapper.findCarrerasByPasantiaId(pasantia.getIdPasantia());
            boolean pertenece = carrerasHabilitadas.stream()
                    .anyMatch(c -> c.getNombre() != null && c.getNombre().equalsIgnoreCase(estudiante.getEspecialidad()));
            if (!pertenece) {
                throw new IllegalArgumentException("Carrera no permitida");
            }
        }

        // Verificar que la pasantía esté en estado PUBLICADA
        if (pasantia.getEstado() != EstadoPasantia.PUBLICADA) {
            throw new IllegalStateException("La pasantía no está disponible para postulaciones. Estado actual: " + pasantia.getEstado());
        }

        // Verificar que la pasantía no haya caducado
        if (pasantia.getFechaCaducidad() != null && pasantia.getFechaCaducidad().isBefore(LocalDate.now())) {
            throw new IllegalStateException("La pasantía ha caducado y ya no acepta postulaciones");
        }

        // Validar CV adjunto (opcional)
        if (request.getIdCv() != null) {
            Optional<Cv> cvOpt = cvMapper.findById(request.getIdCv());
            if (cvOpt.isEmpty() || !request.getIdEstudiante().equals(cvOpt.get().getIdEstudiante())) {
                throw new IllegalArgumentException("El CV seleccionado no existe o no pertenece al estudiante");
            }
        }

        // Verificar que el estudiante no haya postulado ya a esta pasantía
        boolean yaPostulo = postulacionMapper.existsByEstudianteAndPasantia(
                request.getIdEstudiante(), 
                request.getIdPasantia()
        );
        log.debug("Ya postuló? estudianteId={}, pasantiaId={}, yaPostulo={}", request.getIdEstudiante(), request.getIdPasantia(), yaPostulo);
        if (yaPostulo) {
            throw new IllegalStateException("El estudiante ya tiene una postulación para esta pasantía");
        }

        // Convertir DTO a Entity
        Postulacion postulacion = mapperUtil.requestDtoToEntity(request);
        postulacion.setPasantia(pasantia);
        postulacion.setEstudiante(estudiante);
        postulacion.setEstado(EstadoPostulacion.POSTULADO);
        postulacion.setIdCv(request.getIdCv());

        // Insertar en BD
        postulacionMapper.insert(postulacion);
        log.debug("Notificación empresa. empresaPresent={}, idUsuarioEmpresa={}",
                pasantia.getEmpresa() != null,
                pasantia.getEmpresa() != null ? pasantia.getEmpresa().getIdUsuario() : null);
        // Notificar a la empresa
        if (pasantia.getEmpresa() != null && pasantia.getEmpresa().getIdUsuario() != null) {
            String mensaje = "Nueva postulación recibida para la pasantía: " + pasantia.getTitulo();
            notificacionService.crearNotificacion(pasantia.getEmpresa().getIdUsuario(), mensaje);
        }

        // Retornar con relaciones cargadas
        PostulacionResponseDTO responseDto = mapperUtil.entityToResponseDto(
                postulacionMapper.findByIdWithRelations(postulacion.getIdPostulacion()).orElseThrow()
        );
        enriquecerNombreCv(responseDto);
        return responseDto;
    }

    /**
     * Actualizar una postulación existente
     */
    public PostulacionResponseDTO actualizarPostulacion(Integer id, PostulacionRequestDTO request) {
        // Validar que la postulación existe
        Postulacion postulacionExistente = postulacionMapper.findById(id)
                .orElseThrow(() -> new IllegalArgumentException(POSTULACION_NO_ENCONTRADA_PREFIX + id));

        // Validar que solo se modifiquen postulaciones en POSTULADO
        if (postulacionExistente.getEstado() != EstadoPostulacion.POSTULADO) {
            throw new IllegalStateException("Solo se pueden modificar postulaciones en estado POSTULADO");
        }

        // Actualizar campos
        mapperUtil.updateEntityFromRequestDto(request, postulacionExistente);
        postulacionMapper.update(postulacionExistente);

        // Retornar actualizada
        return mapperUtil.entityToResponseDto(
                postulacionMapper.findByIdWithRelations(id).orElseThrow()
        );
    }

    /**
     * Cambiar el estado de una postulación
     */
    public PostulacionResponseDTO actualizarEstado(Integer id, ActualizarEstadoPostulacionDTO request) {
        Postulacion postulacion = postulacionMapper.findByIdWithRelations(id)
                .orElseThrow(() -> new IllegalArgumentException(POSTULACION_NO_ENCONTRADA_PREFIX + id));

        // Validar transición de estado
        validarTransicionEstado(postulacion.getEstado(), request.getEstado());

        // Si el estado es ACEPTADO, validar datos del contrato (opcional o requerido)
        if (request.getEstado() == EstadoPostulacion.ACEPTADO) {
            if (request.getFechaInicioContrato() == null || request.getDuracionMeses() == null) {
                throw new IllegalArgumentException("Para estado ACEPTADO se requiere fechaInicioContrato y duracionMeses");
            }
            postulacion.setFechaInicioContrato(request.getFechaInicioContrato());
            postulacion.setDuracionMeses(request.getDuracionMeses());
        }

        // Validar que se haya enviado un mensaje (observaciones) al aceptar o rechazar
        if ((request.getEstado() == EstadoPostulacion.ACEPTADO || request.getEstado() == EstadoPostulacion.RECHAZADO) &&
            (request.getObservaciones() == null || request.getObservaciones().trim().isEmpty())) {
            throw new IllegalArgumentException("Es obligatorio dejar un mensaje corto (observaciones) al aceptar o rechazar una postulación");
        }

        postulacion.setEstado(request.getEstado());
        if (request.getObservaciones() != null) {
            postulacion.setObservaciones(request.getObservaciones());
        }
        postulacionMapper.update(postulacion);

        // Notificar al estudiante sobre el cambio de estado
        if (postulacion.getEstudiante() != null && postulacion.getEstudiante().getIdUsuario() != null) {
            String mensaje = "El estado de tu postulación para " + postulacion.getPasantia().getTitulo() + 
                             " ha cambiado a: " + request.getEstado();
            notificacionService.crearNotificacion(postulacion.getEstudiante().getIdUsuario(), mensaje);
        }

        return mapperUtil.entityToResponseDto(
                postulacionMapper.findByIdWithRelations(id).orElseThrow()
        );
    }

    /**
     * Cambiar el estado de una postulación como EMPRESA (ACEPTADO/RECHAZADO),
     * validando que la postulación pertenezca a una pasantía de la empresa autenticada.
     */
    public PostulacionResponseDTO actualizarEstadoComoEmpresa(Integer id, ActualizarEstadoPostulacionDTO request) {
        Postulacion postulacion = postulacionMapper.findByIdWithRelations(id)
                .orElseThrow(() -> new IllegalArgumentException(POSTULACION_NO_ENCONTRADA_PREFIX + id));

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String username = auth.getName();

        Usuario usuario = usuarioService.findByUsername(username)
                .orElseThrow(() -> new SecurityException("Usuario no encontrado: " + username));
        Empresa empresa = empresaMapper.findByIdUsuario(usuario.getIdUsuario());
        if (empresa == null) {
            throw new SecurityException("Empresa no encontrada para el usuario autenticado");
        }

        if (postulacion.getPasantia() == null || postulacion.getPasantia().getEmpresa() == null) {
            throw new IllegalStateException("La postulación no tiene pasantía/empresa asociada");
        }
        Integer pasantiaEmpresaId = postulacion.getPasantia().getEmpresa().getIdEmpresa();
        if (!empresa.getIdEmpresa().equals(pasantiaEmpresaId)) {
            throw new SecurityException("No tienes permiso para modificar una postulación que no pertenece a tu empresa");
        }

        return actualizarEstado(id, request);
    }

    /**
     * Finalizar ciclo de pasantía (EMPRESA):
     * marca una postulación como CUBIERTA (con datos de contrato) y finaliza la pasantía asociada.
     * Se ejecuta en una única transacción para garantizar atomicidad.
     */
    public PostulacionResponseDTO cubrirPostulacionYFinalizarPasantia(Integer id, ActualizarEstadoPostulacionDTO request) {
        if (request.getEstado() != EstadoPostulacion.FINALIZADA) {
            throw new IllegalArgumentException("El estado requerido para finalizar ciclo debe ser FINALIZADA");
        }

        Postulacion postulacion = postulacionMapper.findByIdWithRelations(id)
                .orElseThrow(() -> new IllegalArgumentException(POSTULACION_NO_ENCONTRADA_PREFIX + id));

        // Verificar que el usuario autenticado pertenece a la empresa dueña de la pasantía
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String username = auth.getName();

        Usuario usuario = usuarioService.findByUsername(username)
                .orElseThrow(() -> new SecurityException("Usuario no encontrado: " + username));
        Empresa empresa = empresaMapper.findByIdUsuario(usuario.getIdUsuario());
        if (empresa == null) {
            throw new SecurityException("Empresa no encontrada para el usuario autenticado");
        }

        if (postulacion.getPasantia() == null || postulacion.getPasantia().getEmpresa() == null) {
            throw new IllegalStateException("La postulación no tiene pasantía/empresa asociada");
        }
        Integer pasantiaEmpresaId = postulacion.getPasantia().getEmpresa().getIdEmpresa();
        if (!empresa.getIdEmpresa().equals(pasantiaEmpresaId)) {
            throw new SecurityException("No tienes permiso para finalizar el ciclo de una pasantía que no pertenece a tu empresa");
        }

        // Validar transición (ej: ACEPTADO -> FINALIZADA)
        validarTransicionEstado(postulacion.getEstado(), request.getEstado());

        // Validar datos del contrato
        if (request.getFechaInicioContrato() == null || request.getDuracionMeses() == null) {
            throw new IllegalArgumentException("Para finalizar la pasantía se requiere fechaInicioContrato y duracionMeses");
        }

        postulacion.setFechaInicioContrato(request.getFechaInicioContrato());
        postulacion.setDuracionMeses(request.getDuracionMeses());
        if (request.getObservaciones() != null && !request.getObservaciones().isBlank()) {
            postulacion.setObservaciones(request.getObservaciones());
        }
        postulacion.setEstado(EstadoPostulacion.FINALIZADA);
        postulacionMapper.update(postulacion);

        // Finalizar la pasantía en el mismo commit
        Integer pasantiaId = postulacion.getPasantia().getIdPasantia();
        pasantiaMapper.updateEstado(pasantiaId, EstadoPasantia.FINALIZADA.name());

        // Notificar al estudiante que la postulación pasó a FINALIZADA
        if (postulacion.getEstudiante() != null && postulacion.getEstudiante().getIdUsuario() != null) {
            String mensaje = "El estado de tu postulación para " + postulacion.getPasantia().getTitulo() +
                             " ha cambiado a: " + EstadoPostulacion.FINALIZADA;
            notificacionService.crearNotificacion(postulacion.getEstudiante().getIdUsuario(), mensaje);
        }

        PostulacionResponseDTO responseDto = mapperUtil.entityToResponseDto(
                postulacionMapper.findByIdWithRelations(id).orElseThrow()
        );
        enriquecerNombreCv(responseDto);
        return responseDto;
    }

    /**
     * Obtener postulación por ID con toda la información
     */
    @Transactional(readOnly = true)
    public PostulacionDetalleDTO obtenerPostulacionPorId(Integer id) {
        Postulacion postulacion = postulacionMapper.findByIdWithRelations(id)
                .orElseThrow(() -> new IllegalArgumentException("Postulación no encontrada con ID: " + id));

        // Obtener el usuario autenticado para validar permisos
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String username = auth.getName();
        
        Optional<Usuario> usuarioOpt = usuarioService.findByUsername(username);
        if (usuarioOpt.isPresent()) {
            Usuario usuario = usuarioOpt.get();
            
            // ADMINISTRADOR puede ver cualquier postulación
            if (usuario.getRol() != null && "ADMINISTRADOR".equals(usuario.getRol().getNombre())) {
                // Permitir acceso sin restricciones
                return mapperUtil.entityToDetalleDto(postulacion);
            }
            
            // Buscar la empresa asociada al usuario (si es EMPRESA)
            Empresa empresaDelUsuario = empresaMapper.findByIdUsuario(usuario.getIdUsuario());
            
            // Si el usuario es EMPRESA, validar que la postulación sea de sus pasantías
            if (empresaDelUsuario != null) {
                if (postulacion.getPasantia() == null || postulacion.getPasantia().getEmpresa() == null ||
                    !postulacion.getPasantia().getEmpresa().getIdEmpresa().equals(empresaDelUsuario.getIdEmpresa())) {
                    throw new SecurityException(
                        "No tienes permiso para ver esta postulación. Solo puedes ver postulaciones de tus propias pasantías"
                    );
                }
            }
            // Si el usuario es ESTUDIANTE, validar que la postulación sea suya
            else if (postulacion.getEstudiante() != null &&
                     (postulacion.getEstudiante().getIdUsuario() == null ||
                      !postulacion.getEstudiante().getIdUsuario().equals(usuario.getIdUsuario()))) {
                throw new SecurityException(
                    "No tienes permiso para ver esta postulación. Solo puedes ver tus propias postulaciones"
                );
            }
        }

        PostulacionDetalleDTO detalleDto = mapperUtil.entityToDetalleDto(postulacion);
        if (detalleDto.getIdCv() != null && cvMapper != null) {
            cvMapper.findById(detalleDto.getIdCv())
                    .ifPresent(cv -> detalleDto.setNombreArchivoCv(cv.getNombreArchivo()));
        }
        return detalleDto;
    }

    /**
     * Buscar postulaciones con filtros y paginación
     */
    @Transactional(readOnly = true)
    public PaginaDTO<PostulacionResponseDTO> buscarPostulaciones(PostulacionFiltroDTO filtro) {
        // Validar paginación
        if (filtro.getPagina() != null && filtro.getPagina() < 0) {
            filtro.setPagina(0);
        }
        if (filtro.getTamanio() != null && (filtro.getTamanio() < 1 || filtro.getTamanio() > 100)) {
            filtro.setTamanio(20);
        }

        // Buscar con filtros
        List<Postulacion> postulaciones = postulacionMapper.findWithFilters(filtro);
        long total = postulacionMapper.countWithFilters(filtro);

        // Convertir a DTOs
        List<PostulacionResponseDTO> dtos = postulaciones.stream()
                .map(mapperUtil::entityToResponseDto)
                .toList();

        // Crear página
        PaginaDTO<PostulacionResponseDTO> pagina = new PaginaDTO<>();
        pagina.setContenido(dtos);
        pagina.setTotalElementos(total);
        pagina.setPaginaActual(filtro.getPagina() != null ? filtro.getPagina() : 0);
        pagina.setTamanioPagina(filtro.getTamanio() != null ? filtro.getTamanio() : 20);
        pagina.setTotalPaginas((int) Math.ceil((double) total / pagina.getTamanioPagina()));

        return pagina;
    }

    /**
     * Obtener postulaciones por estudiante
     */
    @Transactional(readOnly = true)
    public List<PostulacionResponseDTO> obtenerPostulacionesPorEstudiante(Integer estudianteId) {
        List<Postulacion> postulaciones = postulacionMapper.findByEstudiante(estudianteId);
        return postulaciones.stream()
                .map(mapperUtil::entityToResponseDto)
                .toList();
    }

    /**
     * Obtener postulaciones por pasantía
     */
    @Transactional(readOnly = true)
    public List<PostulacionResponseDTO> obtenerPostulacionesPorPasantia(Integer pasantiaId) {
        List<Postulacion> postulaciones = postulacionMapper.findByPasantiaId(pasantiaId);
        return postulaciones.stream()
                .map(mapperUtil::entityToResponseDto)
                .toList();
    }

    /**
     * Obtener todas las postulaciones de una pasantía con información completa de estudiantes
     */
    @Transactional(readOnly = true)
    public List<PostulacionResponseDTO> obtenerTodasPostulacionesPorPasantia(Integer pasantiaId) {
        // Obtener el usuario autenticado para validar permisos
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String username = auth.getName();
        
        // Si el usuario es EMPRESA, validar que la pasantía pertenece a su empresa
        Optional<Usuario> usuarioOpt = usuarioService.findByUsername(username);
        if (usuarioOpt.isPresent()) {
            Usuario usuario = usuarioOpt.get();
            
            // ADMINISTRADOR puede ver postulaciones de cualquier pasantía
            if (usuario.getRol() != null && "ADMINISTRADOR".equals(usuario.getRol().getNombre())) {
                // Permitir acceso sin restricciones
            } else {
                // Para EMPRESA, validar que la pasantía sea suya
                Empresa empresaDelUsuario = empresaMapper.findByIdUsuario(usuario.getIdUsuario());
                
                if (empresaDelUsuario != null) {
                    // Obtener la pasantía para verificar su empresa
                    Optional<Pasantia> pasantiaOpt = pasantiaMapper.findById(pasantiaId);
                    if (pasantiaOpt.isPresent()) {
                        Pasantia pasantia = pasantiaOpt.get();
                        // Validar que la pasantía pertenece a la empresa del usuario autenticado
                        if (pasantia.getEmpresa() == null || 
                            !pasantia.getEmpresa().getIdEmpresa().equals(empresaDelUsuario.getIdEmpresa())) {
                            throw new SecurityException(
                                "No tienes permiso para ver postulaciones de una pasantía que no pertenece a tu empresa"
                            );
                        }
                    } else {
                        throw new IllegalArgumentException("La pasantía especificada no existe");
                    }
                }
            }
        }
        
        List<PostulacionResponseDTO> postulaciones = postulacionMapper.findAllByPasantiaId(pasantiaId);
        
        // Calcular campos adicionales
        postulaciones.forEach(dto -> {
            dto.setEsEditable(
                    dto.getEstado() == EstadoPostulacion.POSTULADO
            );
        });
        
        return postulaciones;
    }

    /**
     * Obtener todas las postulaciones
     */
    @Transactional(readOnly = true)
    public List<PostulacionResponseDTO> consultarPostulaciones() {
        List<PostulacionResponseDTO> postulaciones = postulacionMapper.findAllResponse();

        // Calcular campos adicionales
        postulaciones.forEach(dto -> {
            dto.setEsEditable(
                    dto.getEstado() == EstadoPostulacion.POSTULADO
            );
        });

        return postulaciones;
    }


    /**
     * Eliminar postulación (solo si está en POSTULADO)
     */
    public void eliminarPostulacion(Integer id) {
        Postulacion postulacion = postulacionMapper.findById(id)
                .orElseThrow(() -> new IllegalArgumentException(POSTULACION_NO_ENCONTRADA_PREFIX + id));

        // Solo se pueden eliminar postulaciones en POSTULADO
        if (postulacion.getEstado() != EstadoPostulacion.POSTULADO) {
            throw new IllegalStateException(
                    "Solo se pueden eliminar postulaciones en estado POSTULADO. Estado actual: " + postulacion.getEstado()
            );
        }

        postulacionMapper.delete(id);
    }

    /**
     * Validar transiciones de estado permitidas
     */
    private void validarTransicionEstado(EstadoPostulacion estadoActual, EstadoPostulacion nuevoEstado) {
        switch (estadoActual) {
            case POSTULADO:
                if (nuevoEstado != EstadoPostulacion.ACEPTADO && nuevoEstado != EstadoPostulacion.RECHAZADO) {
                    throw new IllegalStateException(
                            "Desde POSTULADO solo se puede pasar a ACEPTADO o RECHAZADO"
                    );
                }
                break;
            case ACEPTADO:
                if (nuevoEstado != EstadoPostulacion.FINALIZADA) {
                    throw new IllegalStateException(
                            "Desde ACEPTADO solo se puede pasar a FINALIZADA"
                    );
                }
                break;
            case RECHAZADO:
                throw new IllegalStateException(
                        "No se puede cambiar el estado de una postulación RECHAZADA"
                );
            case FINALIZADA:
                throw new IllegalStateException(
                        "No se puede cambiar el estado de una postulación FINALIZADA"
                );
        }
    }
    @Transactional(readOnly = true)
    public List<PostulacionResponseDTO> consultarMisPostulaciones() {
        // Recuperar usuario autenticado
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String username = auth.getName();

        // Buscar el usuario en BD
        Optional<Usuario> usuarioOpt = usuarioService.findByUsername(username);
        if (usuarioOpt.isEmpty()) {
            throw new RuntimeException("Usuario no encontrado");
        }
        Usuario usuario = usuarioOpt.get();
        log.debug("Consultar mis postulaciones. usuarioId={}", usuario.getIdUsuario());
        // Buscar postulaciones por idUsuario
        List<PostulacionResponseDTO> postulaciones = postulacionMapper.findByUsuarioId(usuario.getIdUsuario());

        // Calcular campos adicionales
        postulaciones.forEach(dto -> {
            dto.setEsEditable(
                    dto.getEstado() == EstadoPostulacion.POSTULADO
            );
            dto.setFechaActualizacion(null); // o LocalDateTime.now() si querés setearlo
        });

        return postulaciones;
    }

    /**
     * Obtener postulación del usuario autenticado para una pasantía específica
     */
    @Transactional(readOnly = true)
    public Optional<PostulacionResponseDTO> obtenerPostulacionPorPasantia(Integer pasantiaId) {
        // Recuperar usuario autenticado
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String username = auth.getName();

        // Buscar el usuario en BD
        Optional<Usuario> usuarioOpt = usuarioService.findByUsername(username);
        if (usuarioOpt.isEmpty()) {
            return Optional.empty();
        }

        Usuario usuario = usuarioOpt.get();

        // Buscar el estudiante asociado al usuario
        Optional<Estudiante> estudianteOpt = estudianteMapper.findByUsuarioId(usuario.getIdUsuario());
        if (estudianteOpt.isEmpty()) {
            return Optional.empty();
        }

        Estudiante estudiante = estudianteOpt.get();

        // Buscar postulación por estudiante y pasantía
        Optional<Postulacion> postulacionOpt = postulacionMapper.findByEstudianteAndPasantia(
                estudiante.getIdEstudiante(), 
                pasantiaId
        );

        if (postulacionOpt.isEmpty()) {
            return Optional.empty();
        }

        // Convertir a DTO
        PostulacionResponseDTO dto = mapperUtil.entityToResponseDto(postulacionOpt.get());
        dto.setEsEditable(
                dto.getEstado() == EstadoPostulacion.POSTULADO
        );
        enriquecerNombreCv(dto);

        return Optional.of(dto);
    }

    private void enriquecerNombreCv(PostulacionResponseDTO dto) {
        if (dto != null && dto.getIdCv() != null && cvMapper != null) {
            cvMapper.findById(dto.getIdCv())
                    .ifPresent(cv -> dto.setNombreArchivoCv(cv.getNombreArchivo()));
        }
    }

    /**
     * Obtener postulaciones de la empresa autenticada
     */
    @Transactional(readOnly = true)
    public List<PostulacionResponseDTO> obtenerPostulacionesMiEmpresa() {
        // Recuperar usuario autenticado
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String username = auth.getName();

        // Buscar el usuario en BD
        Optional<Usuario> usuarioOpt = usuarioService.findByUsername(username);
        if (usuarioOpt.isEmpty()) {
            throw new RuntimeException("Usuario no encontrado");
        }
        Usuario usuario = usuarioOpt.get();

        // Buscar la empresa asociada al usuario
        Empresa empresa = empresaMapper.findByIdUsuario(usuario.getIdUsuario());
        if (empresa == null) {
            throw new RuntimeException("Empresa no encontrada para el usuario");
        }

        // Buscar postulaciones de las pasantías de la empresa
        List<PostulacionResponseDTO> postulaciones = postulacionMapper.findByEmpresaId(empresa.getIdEmpresa());

        // Calcular campos adicionales
        postulaciones.forEach(dto -> {
            dto.setEsEditable(
                    dto.getEstado() == EstadoPostulacion.POSTULADO
            );
        });

        return postulaciones;
    }
}

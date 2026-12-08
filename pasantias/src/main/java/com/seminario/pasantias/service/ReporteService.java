package com.seminario.pasantias.service;

import com.seminario.pasantias.dto.response.PostulacionResponseDTO;
import com.seminario.pasantias.dto.response.ReporteResumenDTO;
import com.seminario.pasantias.dto.response.ReporteResumenDTO.ItemConteo;
import com.seminario.pasantias.entity.Carrera;
import com.seminario.pasantias.entity.Empresa;
import com.seminario.pasantias.entity.EstadoPasantia;
import com.seminario.pasantias.entity.Pasantia;
import com.seminario.pasantias.persistence.EmpresaMapper;
import com.seminario.pasantias.persistence.EstudianteMapper;
import com.seminario.pasantias.persistence.PasantiaMapper;
import com.seminario.pasantias.persistence.PostulacionMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@Transactional(readOnly = true)
public class ReporteService {

    private final PasantiaMapper pasantiaMapper;
    private final PostulacionMapper postulacionMapper;
    private final EmpresaMapper empresaMapper;
    private final EstudianteMapper estudianteMapper;

    public ReporteService(
            PasantiaMapper pasantiaMapper,
            PostulacionMapper postulacionMapper,
            EmpresaMapper empresaMapper,
            EstudianteMapper estudianteMapper) {
        this.pasantiaMapper = pasantiaMapper;
        this.postulacionMapper = postulacionMapper;
        this.empresaMapper = empresaMapper;
        this.estudianteMapper = estudianteMapper;
    }

    public ReporteResumenDTO obtenerResumen() {
        List<Pasantia> pasantias = pasantiaMapper.findAll();
        List<PostulacionResponseDTO> postulaciones = postulacionMapper.findAllResponse();
        List<Empresa> empresas = empresaMapper.findAll();
        int totalEstudiantes = estudianteMapper.findAllActive().size();

        long pasantiasPublicadas = pasantias.stream()
                .filter(p -> p.getEstado() == EstadoPasantia.PUBLICADA)
                .count();
        long pasantiasFinalizadas = pasantias.stream()
                .filter(p -> p.getEstado() == EstadoPasantia.FINALIZADA)
                .count();

        long postPostulado = countPostulacionesEstado(postulaciones, "POSTULADO");
        long postAceptado = countPostulacionesEstado(postulaciones, "ACEPTADO");
        long postRechazado = countPostulacionesEstado(postulaciones, "RECHAZADO");
        long postFinalizada = countPostulacionesEstado(postulaciones, "FINALIZADA");

        long empresasActivas = empresas.stream()
                .filter(e -> Boolean.TRUE.equals(e.getActivo()) || e.getActivo() == null)
                .count();

        Map<String, Long> porCarrera = new HashMap<>();
        Map<String, Long> porModalidad = new HashMap<>();
        Map<String, Long> porEmpresa = new HashMap<>();

        for (Pasantia p : pasantias) {
            String modalidad = p.getModalidad() != null && !p.getModalidad().isBlank()
                    ? p.getModalidad()
                    : "Sin especificar";
            porModalidad.merge(modalidad, 1L, Long::sum);

            String empNombre = p.getEmpresa() != null && p.getEmpresa().getNombre() != null
                    ? p.getEmpresa().getNombre()
                    : "Sin empresa";
            porEmpresa.merge(empNombre, 1L, Long::sum);

            if (p.getCarreras() != null && !p.getCarreras().isEmpty()) {
                for (Carrera c : p.getCarreras()) {
                    String nombreCarrera = c != null && c.getNombre() != null ? c.getNombre() : "Sin carrera";
                    porCarrera.merge(nombreCarrera, 1L, Long::sum);
                }
            } else {
                porCarrera.merge("Sin carrera asignada", 1L, Long::sum);
            }
        }

        return new ReporteResumenDTO(
                pasantias.size(),
                pasantiasPublicadas,
                pasantiasFinalizadas,
                postulaciones.size(),
                postPostulado,
                postAceptado,
                postRechazado,
                postFinalizada,
                empresas.size(),
                empresasActivas,
                totalEstudiantes,
                toSortedItems(porCarrera, 10),
                toSortedItems(porModalidad, 10),
                toSortedItems(porEmpresa, 8)
        );
    }

    private long countPostulacionesEstado(List<PostulacionResponseDTO> list, String estado) {
        return list.stream()
                .filter(p -> p.getEstado() != null && estado.equalsIgnoreCase(p.getEstado().name()))
                .count();
    }

    private List<ItemConteo> toSortedItems(Map<String, Long> map, int limit) {
        return map.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue(Comparator.reverseOrder())
                        .thenComparing(Map.Entry.comparingByKey()))
                .limit(limit)
                .map(e -> new ItemConteo(e.getKey(), e.getValue()))
                .toList();
    }
}

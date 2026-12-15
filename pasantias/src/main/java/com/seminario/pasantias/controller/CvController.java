package com.seminario.pasantias.controller;

import com.seminario.pasantias.dto.CvDto;
import com.seminario.pasantias.entity.Cv;
import com.seminario.pasantias.entity.Empresa;
import com.seminario.pasantias.entity.Estudiante;
import com.seminario.pasantias.entity.Usuario;
import com.seminario.pasantias.persistence.EstudianteMapper;
import com.seminario.pasantias.persistence.PostulacionMapper;
import com.seminario.pasantias.response.GenericResponse;
import com.seminario.pasantias.security.SecurityService;
import com.seminario.pasantias.service.CvService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

@RestController
@RequestMapping("/cvs")
@CrossOrigin(
        origins = {
                "http://localhost:3000",
                "http://localhost:5173",
                "http://127.0.0.1:5173",
                "http://localhost:4173",
                "http://127.0.0.1:4173"
        },
        methods = {RequestMethod.GET, RequestMethod.POST, RequestMethod.PUT, RequestMethod.DELETE, RequestMethod.OPTIONS},
        allowedHeaders = "*")
public class CvController {

    @Autowired
    private CvService cvService;

    @Autowired
    private SecurityService securityService;

    @Autowired
    private EstudianteMapper estudianteMapper;

    @Autowired
    private PostulacionMapper postulacionMapper;

    private boolean esDuenoEstudiante(Integer idEstudiante) {
        if (securityService.esAdministrador()) {
            return true;
        }
        Usuario actual = securityService.getUsuarioAutenticado();
        Optional<Estudiante> estOpt = estudianteMapper.findById(idEstudiante);
        return estOpt.isPresent()
                && estOpt.get().getIdUsuario() != null
                && estOpt.get().getIdUsuario().equals(actual.getIdUsuario());
    }

    @PostMapping("/subirCV")
    @SecurityRequirement(name = "Bearer Authentication")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'ESTUDIANTE')")
    public GenericResponse subirCv(@RequestParam("file") MultipartFile file, @RequestParam("idEstudiante") Integer idEstudiante) {
        GenericResponse response = new GenericResponse();
        try {
            if (!esDuenoEstudiante(idEstudiante)) {
                response.setCode(-1);
                response.setMessage("No tienes permiso para subir CVs a este estudiante.");
                return response;
            }
            if (!"application/pdf".equals(file.getContentType())) {
                response.setCode(-1);
                response.setMessage("Solo se permiten archivos PDF.");
                return response;
            }
            cvService.subirCv(file, idEstudiante);
            response.setCode(0);
            response.setMessage("CV subido exitosamente.");
            return response;
        } catch (IOException e) {
            response.setCode(-1);
            response.setMessage("Error al leer el archivo: " + e.getMessage());
            return response;
        } catch (Exception e) {
            response.setCode(-1);
            response.setMessage("Error al subir el CV: " + e.getMessage());
            return response;
        }
    }

    @GetMapping("/getCV")
    @SecurityRequirement(name = "Bearer Authentication")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'ESTUDIANTE')")
    public ResponseEntity<List<CvDto>> listarCvs(@RequestParam("idEstudiante") Integer idEstudiante) {
        if (!esDuenoEstudiante(idEstudiante)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        List<CvDto> cvs = cvService.listarCvsPorEstudiante(idEstudiante);
        return new ResponseEntity<>(cvs, HttpStatus.OK);
    }

    @GetMapping("/descargarCV/{id}")
    @SecurityRequirement(name = "Bearer Authentication")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'ESTUDIANTE', 'EMPRESA')")
    public ResponseEntity<byte[]> descargarCv(@PathVariable Integer id) {
        Optional<Cv> cvOpt = cvService.descargarCv(id);
        if (cvOpt.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        Cv cv = cvOpt.get();

        boolean autorizado = false;
        if (securityService.esAdministrador()) {
            autorizado = true;
        } else if (securityService.esEstudiante()) {
            autorizado = esDuenoEstudiante(cv.getIdEstudiante());
        } else if (securityService.esEmpresa()) {
            try {
                Empresa empresa = securityService.getEmpresaDelUsuario();
                autorizado = postulacionMapper.existsCvInEmpresaPostulaciones(cv.getIdCv(), empresa.getIdEmpresa());
            } catch (SecurityException ignored) {
                autorizado = false;
            }
        }

        if (!autorizado) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + cv.getNombreArchivo() + "\"")
                .body(cv.getDatosCv());
    }

    @DeleteMapping("/eliminarCV/{id}")
    @SecurityRequirement(name = "Bearer Authentication")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'ESTUDIANTE')")
    public GenericResponse eliminarCv(@PathVariable Integer id) {
        GenericResponse response = new GenericResponse();
        try {
            Optional<Cv> cvOpt = cvService.descargarCv(id);
            if (cvOpt.isEmpty()) {
                response.setCode(-1);
                response.setMessage("CV no encontrado.");
                return response;
            }
            if (!esDuenoEstudiante(cvOpt.get().getIdEstudiante())) {
                response.setCode(-1);
                response.setMessage("No tienes permiso para eliminar este CV.");
                return response;
            }
            cvService.eliminarCv(id);
            response.setCode(0);
            response.setMessage("CV eliminado exitosamente.");
            return response;
        } catch (Exception e) {
            response.setCode(-1);
            response.setMessage("Error al eliminar el CV: " + e.getMessage());
            return response;
        }
    }
}

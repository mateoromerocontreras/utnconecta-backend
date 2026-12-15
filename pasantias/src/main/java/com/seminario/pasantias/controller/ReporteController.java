package com.seminario.pasantias.controller;

import com.seminario.pasantias.dto.response.ReporteResumenDTO;
import com.seminario.pasantias.service.ReporteService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/reportes")
@CrossOrigin(origins = {"http://localhost:3000", "http://localhost:5173"}, allowedHeaders = "*")
public class ReporteController {

    private final ReporteService reporteService;

    public ReporteController(ReporteService reporteService) {
        this.reporteService = reporteService;
    }

    @GetMapping("/resumen")
    @SecurityRequirement(name = "Bearer Authentication")
    @PreAuthorize("hasRole('ADMINISTRADOR')")
    public ResponseEntity<ReporteResumenDTO> obtenerResumen() {
        return ResponseEntity.ok(reporteService.obtenerResumen());
    }
}

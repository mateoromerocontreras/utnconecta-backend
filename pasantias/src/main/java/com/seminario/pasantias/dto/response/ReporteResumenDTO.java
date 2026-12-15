package com.seminario.pasantias.dto.response;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ReporteResumenDTO {
    private long totalPasantias;
    private long pasantiasPublicadas;
    private long pasantiasFinalizadas;

    private long totalPostulaciones;
    private long postulacionesPostulado;
    private long postulacionesAceptado;
    private long postulacionesRechazado;
    private long postulacionesFinalizada;

    private long totalEmpresas;
    private long empresasActivas;
    private long totalEstudiantes;

    private List<ItemConteo> pasantiasPorCarrera;
    private List<ItemConteo> pasantiasPorModalidad;
    private List<ItemConteo> topEmpresas;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ItemConteo {
        private String label;
        private long count;
    }
}

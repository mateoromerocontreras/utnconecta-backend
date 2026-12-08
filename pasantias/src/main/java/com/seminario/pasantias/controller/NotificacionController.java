package com.seminario.pasantias.controller;

import com.seminario.pasantias.entity.Notificacion;
import com.seminario.pasantias.entity.Usuario;
import com.seminario.pasantias.service.NotificacionService;
import com.seminario.pasantias.service.UsuarioService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Optional;

@RestController
@RequestMapping("/notificaciones")
public class NotificacionController {

    @Autowired
    private NotificacionService notificacionService;

    @Autowired
    private UsuarioService usuarioService;

    private Optional<Usuario> getAuthenticatedUsuario() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            return Optional.empty();
        }
        return usuarioService.findByUsername(auth.getName());
    }

    private boolean canAccessUser(Usuario authUser, Integer targetUserId) {
        if (authUser == null) return false;
        String rol = authUser.getRol() != null ? authUser.getRol().getNombre() : "";
        return "ADMINISTRADOR".equals(rol) || authUser.getIdUsuario().equals(targetUserId);
    }

    @GetMapping("/mis")
    public ResponseEntity<List<Notificacion>> obtenerMisNotificaciones() {
        Optional<Usuario> usuarioOpt = getAuthenticatedUsuario();
        if (usuarioOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return ResponseEntity.ok(notificacionService.obtenerNotificaciones(usuarioOpt.get().getIdUsuario()));
    }

    @GetMapping("/mis/no-leidas")
    public ResponseEntity<Integer> contarMisNoLeidas() {
        Optional<Usuario> usuarioOpt = getAuthenticatedUsuario();
        if (usuarioOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return ResponseEntity.ok(notificacionService.contarNoLeidas(usuarioOpt.get().getIdUsuario()));
    }

    @PutMapping("/mis/marcar-todas-leidas")
    public ResponseEntity<Void> marcarTodasMisLeidas() {
        Optional<Usuario> usuarioOpt = getAuthenticatedUsuario();
        if (usuarioOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        notificacionService.marcarTodasComoLeidas(usuarioOpt.get().getIdUsuario());
        return ResponseEntity.ok().build();
    }

    @GetMapping("/{idUsuario}")
    public ResponseEntity<List<Notificacion>> obtenerNotificaciones(@PathVariable Integer idUsuario) {
        Optional<Usuario> usuarioOpt = getAuthenticatedUsuario();
        if (usuarioOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (!canAccessUser(usuarioOpt.get(), idUsuario)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(notificacionService.obtenerNotificaciones(idUsuario));
    }

    @GetMapping("/no-leidas/{idUsuario}")
    public ResponseEntity<Integer> contarNoLeidas(@PathVariable Integer idUsuario) {
        Optional<Usuario> usuarioOpt = getAuthenticatedUsuario();
        if (usuarioOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (!canAccessUser(usuarioOpt.get(), idUsuario)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(notificacionService.contarNoLeidas(idUsuario));
    }

    @PutMapping("/marcar-leida/{idNotificacion}")
    public ResponseEntity<Void> marcarComoLeida(@PathVariable Integer idNotificacion) {
        Optional<Usuario> usuarioOpt = getAuthenticatedUsuario();
        if (usuarioOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        Notificacion notif = notificacionService.obtenerPorId(idNotificacion);
        if (notif == null) {
            return ResponseEntity.notFound().build();
        }
        if (!canAccessUser(usuarioOpt.get(), notif.getIdUsuario())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        notificacionService.marcarComoLeida(idNotificacion);
        return ResponseEntity.ok().build();
    }

    @PutMapping("/marcar-todas-leidas/{idUsuario}")
    public ResponseEntity<Void> marcarTodasComoLeidas(@PathVariable Integer idUsuario) {
        Optional<Usuario> usuarioOpt = getAuthenticatedUsuario();
        if (usuarioOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (!canAccessUser(usuarioOpt.get(), idUsuario)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        notificacionService.marcarTodasComoLeidas(idUsuario);
        return ResponseEntity.ok().build();
    }
}

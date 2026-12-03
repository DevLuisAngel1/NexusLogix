package com.pe.nexuslogix.controllers;

import com.pe.nexuslogix.models.Despacho;
import com.pe.nexuslogix.models.DetallePedido;
import com.pe.nexuslogix.models.Pedido;
import com.pe.nexuslogix.models.TipoMovimiento;
import com.pe.nexuslogix.repositories.DespachoRepository;
import com.pe.nexuslogix.repositories.DetallePedidoRepository;
import com.pe.nexuslogix.repositories.PedidoRepository;
import com.pe.nexuslogix.security.services.UserDetailsImpl;
import com.pe.nexuslogix.services.InventarioService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/despachos")
public class DespachoController {

    @Autowired
    private DespachoRepository despachoRepository;

    @Autowired
    private PedidoRepository pedidoRepository;

    @Autowired
    private DetallePedidoRepository detallePedidoRepository;

    @Autowired
    private InventarioService inventarioService;

    @GetMapping
    public List<Despacho> listarDespachos() {
        return despachoRepository.findAll();
    }

    @GetMapping("/{id}")
    public ResponseEntity<Despacho> obtenerDespachoPorId(@PathVariable Long id) {
        return despachoRepository.findById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    @Transactional
    public ResponseEntity<?> generarDespacho(@RequestBody Despacho despacho,
                                             @AuthenticationPrincipal UserDetailsImpl usuario) {
        try {
            if (despacho.getOperador() == null) {
                despacho.setOperador(usuario != null ? usuario.getId() : 1L);
            }
            if (despacho.getPedido() == null || despacho.getPedido().getId() == null) {
                throw new IllegalArgumentException("Debe indicar el pedido asociado al despacho.");
            }
            Long pedidoId = despacho.getPedido().getId();
            if (despachoRepository.findByPedidoId(pedidoId).isPresent()) {
                throw new IllegalArgumentException("El pedido ya cuenta con un despacho registrado.");
            }

            Pedido pedido = pedidoRepository.findById(pedidoId)
                    .orElseThrow(() -> new IllegalArgumentException("Pedido no encontrado con ID: " + pedidoId));
            if ("CANCELADO".equalsIgnoreCase(pedido.getEstado())) {
                throw new IllegalArgumentException("No se puede despachar un pedido cancelado.");
            }

            pedido.setEstado("EN_RUTA");
            pedidoRepository.save(pedido);

            despacho.setPedido(pedido);
            despacho.setFechaSalida(LocalDateTime.now());
            if (despacho.getEstado() == null || "EN_TRANSITO".equalsIgnoreCase(despacho.getEstado())) {
                despacho.setEstado("EN_RUTA");
            }
            return ResponseEntity.ok(despachoRepository.save(despacho));
        } catch (IllegalArgumentException e) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @GetMapping("/pedido/{pedidoId}")
    public ResponseEntity<Despacho> consultarPorPedido(@PathVariable Long pedidoId) {
        return despachoRepository.findByPedidoId(pedidoId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PutMapping("/{id}/entregar")
    @Transactional
    public ResponseEntity<?> marcarEntregado(@PathVariable Long id,
                                             @RequestBody Despacho datosEntrega,
                                             @AuthenticationPrincipal UserDetailsImpl usuario) {
        try {
            Despacho despacho = despachoRepository.findById(id)
                    .orElseThrow(() -> new IllegalArgumentException("Despacho no encontrado con ID: " + id));

            boolean yaEstabaEntregado = "ENTREGADO".equalsIgnoreCase(despacho.getEstado());

            despacho.setFechaEntregaReal(LocalDateTime.now());
            despacho.setConformidadRecepcion(datosEntrega.getConformidadRecepcion());
            despacho.setEstado("ENTREGADO");
            despacho.setObservaciones(datosEntrega.getObservaciones());

            Pedido pedido = despacho.getPedido();
            if (!yaEstabaEntregado && pedido != null && !"ENTREGADO".equalsIgnoreCase(pedido.getEstado())) {
                Long responsableId = (usuario != null) ? usuario.getId()
                        : (despacho.getOperador() != null ? despacho.getOperador() : 1L);
                List<DetallePedido> detalles = detallePedidoRepository.findByPedidoId(pedido.getId());
                for (DetallePedido detalle : detalles) {
                    if (detalle.getProducto() != null && detalle.getCantidad() != null && detalle.getCantidad() > 0) {
                        inventarioService.registrarMovimiento(
                                detalle.getProducto(),
                                TipoMovimiento.SALIDA,
                                detalle.getCantidad(),
                                despacho.getGuiaRemision(),
                                "Salida automática por entrega de despacho " + despacho.getGuiaRemision()
                                        + " (Pedido " + pedido.getCodigoPedido() + ")",
                                responsableId
                        );
                    }
                    detalle.setEstadoPicking("RECOLECTADO");
                    detallePedidoRepository.save(detalle);
                }
                pedido.setEstado("ENTREGADO");
                pedidoRepository.save(pedido);
            }

            return ResponseEntity.ok(despachoRepository.save(despacho));
        } catch (IllegalArgumentException e) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }
}

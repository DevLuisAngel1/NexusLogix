package com.pe.nexuslogix.controllers;

import com.pe.nexuslogix.models.Cliente;
import com.pe.nexuslogix.models.DetallePedido;
import com.pe.nexuslogix.models.Pedido;
import com.pe.nexuslogix.models.Producto;
import com.pe.nexuslogix.models.TipoMovimiento;
import com.pe.nexuslogix.repositories.ClienteRepository;
import com.pe.nexuslogix.repositories.DetallePedidoRepository;
import com.pe.nexuslogix.repositories.PedidoRepository;
import com.pe.nexuslogix.repositories.ProductoRepository;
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
@RequestMapping("/api/pedidos")
public class PedidoController {

    @Autowired
    private PedidoRepository pedidoRepository;

    @Autowired
    private DetallePedidoRepository detallePedidoRepository;

    @Autowired
    private ProductoRepository productoRepository;

    @Autowired
    private ClienteRepository clienteRepository;

    @Autowired
    private InventarioService inventarioService;

    private final com.fasterxml.jackson.databind.ObjectMapper objectMapper =
            com.fasterxml.jackson.databind.json.JsonMapper.builder()
                    .findAndAddModules()
                    .build();

    @GetMapping
    public List<Pedido> listarPedidos(@RequestParam(required = false) String estado) {
        if (estado != null && !estado.isEmpty()) {
            return pedidoRepository.findByEstado(estado);
        }
        return pedidoRepository.findAll();
    }

    @GetMapping("/{id}")
    public ResponseEntity<Map<String, Object>> obtenerPedidoConDetalles(@PathVariable Long id) {
        Pedido pedido = pedidoRepository.findById(id).orElse(null);
        if (pedido == null) {
            return ResponseEntity.notFound().build();
        }
        List<DetallePedido> detalles = detallePedidoRepository.findByPedidoId(id);

        return ResponseEntity.ok(Map.of(
            "cabecera", pedido,
            "detalle_pedidos", detalles
        ));
    }

    @PostMapping
    @Transactional
    public ResponseEntity<?> crearPedido(@RequestBody Map<String, Object> payload,
                                         @AuthenticationPrincipal UserDetailsImpl usuario) {
        try {
            if (payload == null || payload.get("pedido") == null) {
                throw new IllegalArgumentException("Los datos del pedido son obligatorios.");
            }
            Pedido pedido = objectMapper.convertValue(payload.get("pedido"), Pedido.class);
            if (pedido.getCliente() == null || pedido.getCliente().getId() == null) {
                throw new IllegalArgumentException("Debe seleccionar un cliente válido.");
            }
            Cliente cliente = clienteRepository.findById(pedido.getCliente().getId())
                    .orElseThrow(() -> new IllegalArgumentException("Cliente no encontrado con ID: " + pedido.getCliente().getId()));
            pedido.setCliente(cliente);
            if (pedido.getUsuario() == null) {
                pedido.setUsuario(usuario != null ? usuario.getId() : 1L);
            }

            List<?> rawDetalles = (List<?>) payload.get("detalles");
            List<DetallePedido> detalles = (rawDetalles != null) ? rawDetalles.stream()
                    .map(item -> objectMapper.convertValue(item, DetallePedido.class))
                    .toList() : List.of();

            if (detalles.isEmpty()) {
                throw new IllegalArgumentException("El pedido debe contener al menos un producto.");
            }

            // Validar productos, cantidades y stock disponible antes de guardar
            for (DetallePedido detalle : detalles) {
                if (detalle.getProducto() == null || detalle.getCantidad() == null || detalle.getCantidad() <= 0) {
                    throw new IllegalArgumentException("Cada línea del pedido requiere un producto y cantidad mayor a 0.");
                }
                Producto prod = productoRepository.findById(detalle.getProducto())
                        .orElseThrow(() -> new IllegalArgumentException("Producto no encontrado con ID: " + detalle.getProducto()));
                if (!Boolean.TRUE.equals(prod.getEstado())) {
                    throw new IllegalArgumentException("El producto '" + prod.getNombre() + "' está descontinuado.");
                }
                if (prod.getStockActual() < detalle.getCantidad()) {
                    throw new IllegalArgumentException("Stock insuficiente para '" + prod.getNombre()
                            + "'. Disponible: " + prod.getStockActual() + ", solicitado: " + detalle.getCantidad() + ".");
                }
                if (detalle.getPrecioUnitario() == null) {
                    detalle.setPrecioUnitario(prod.getPrecioUnitario());
                }
            }

            pedido.setFechaPedido(LocalDateTime.now());
            pedido.setEstado("PENDIENTE");

            double subtotalGeneral = 0.0;
            Pedido pedidoGuardado = pedidoRepository.save(pedido);

            for (DetallePedido detalle : detalles) {
                detalle.setPedido(pedidoGuardado);
                double subdet = detalle.getCantidad() * detalle.getPrecioUnitario();
                detalle.setSubtotal(subdet);
                detalle.setEstadoPicking("PENDIENTE");
                detallePedidoRepository.save(detalle);
                subtotalGeneral += subdet;
            }

            // Cálculo automático de IGV (18%) y Total
            double igv = subtotalGeneral * 0.18;
            double total = subtotalGeneral + igv;

            pedidoGuardado.setSubtotal(subtotalGeneral);
            pedidoGuardado.setIgv(igv);
            pedidoGuardado.setTotal(total);

            return ResponseEntity.ok(pedidoRepository.save(pedidoGuardado));
        } catch (IllegalArgumentException e) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @RequestMapping(value = "/{id}/estado", method = {RequestMethod.PUT, RequestMethod.PATCH})
    @Transactional
    public ResponseEntity<?> actualizarEstado(@PathVariable Long id,
                                              @RequestBody Map<String, String> body,
                                              @AuthenticationPrincipal UserDetailsImpl usuario) {
        try {
            Pedido pedido = pedidoRepository.findById(id)
                    .orElseThrow(() -> new IllegalArgumentException("Pedido no encontrado con ID: " + id));
            String estadoAnterior = pedido.getEstado();
            String nuevoEstado = body.get("estado");
            if (nuevoEstado == null || nuevoEstado.isBlank()) {
                throw new IllegalArgumentException("El nuevo estado es obligatorio.");
            }
            if ("PREPARADO".equalsIgnoreCase(nuevoEstado)) {
                nuevoEstado = "EN_PREPARACION";
            }

            // Si pasa a ENTREGADO directamente desde un estado previo distinto de ENTREGADO, descontar stock y registrar Kárdex
            if ("ENTREGADO".equalsIgnoreCase(nuevoEstado) && !"ENTREGADO".equalsIgnoreCase(estadoAnterior)) {
                Long responsableId = (usuario != null) ? usuario.getId()
                        : (pedido.getUsuario() != null ? pedido.getUsuario() : 1L);
                List<DetallePedido> detalles = detallePedidoRepository.findByPedidoId(id);
                for (DetallePedido detalle : detalles) {
                    if (detalle.getProducto() != null && detalle.getCantidad() != null && detalle.getCantidad() > 0) {
                        inventarioService.registrarMovimiento(
                                detalle.getProducto(),
                                TipoMovimiento.SALIDA,
                                detalle.getCantidad(),
                                pedido.getCodigoPedido(),
                                "Salida automática por entrega de pedido " + pedido.getCodigoPedido(),
                                responsableId
                        );
                    }
                    detalle.setEstadoPicking("RECOLECTADO");
                    detallePedidoRepository.save(detalle);
                }
            }

            pedido.setEstado(nuevoEstado.toUpperCase());
            return ResponseEntity.ok(pedidoRepository.save(pedido));
        } catch (IllegalArgumentException e) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }
}

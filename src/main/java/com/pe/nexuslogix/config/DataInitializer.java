package com.pe.nexuslogix.config;

import com.pe.nexuslogix.models.*;
import com.pe.nexuslogix.repositories.*;
import com.pe.nexuslogix.services.InventarioService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Inicializa datos base de catálogo, roles y usuarios solo cuando la base de datos está vacía
 * (útil al desplegar por primera vez en la nube, por ejemplo Render + MySQL externo).
 */
@Configuration
public class DataInitializer {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    @Bean
    CommandLineRunner seedBaseData(RoleRepository roleRepository,
                                   UserRepository userRepository,
                                   CategoriaRepository categoriaRepository,
                                   ClienteRepository clienteRepository,
                                   ProductoRepository productoRepository,
                                   InventarioService inventarioService,
                                   PasswordEncoder passwordEncoder) {
        return args -> {
            if (roleRepository.count() == 0) {
                roleRepository.save(Role.builder().nombre("ROLE_ADMINISTRADOR").descripcion("Control total del sistema").build());
                roleRepository.save(Role.builder().nombre("ROLE_JEFE_ALMACEN").descripcion("Gestión de catálogo y kárdex").build());
                roleRepository.save(Role.builder().nombre("ROLE_OPERADOR_DESPACHO").descripcion("Despachos y guías de remisión").build());
                roleRepository.save(Role.builder().nombre("ROLE_CLIENTE_COMERCIAL").descripcion("Portal B2B de clientes").build());
                log.info("Roles base inicializados.");
            }

            if (userRepository.count() == 0) {
                Role adminRole = roleRepository.findByNombre("ROLE_ADMINISTRADOR").orElseThrow();
                Role almacenRole = roleRepository.findByNombre("ROLE_JEFE_ALMACEN").orElseThrow();
                Role despachoRole = roleRepository.findByNombre("ROLE_OPERADOR_DESPACHO").orElseThrow();
                Role clienteRole = roleRepository.findByNombre("ROLE_CLIENTE_COMERCIAL").orElseThrow();

                userRepository.save(User.builder()
                        .username("admin").email("admin@nexuslogix.pe")
                        .password(passwordEncoder.encode("admin123password"))
                        .nombre("Carlos").apellido("Mendoza").area("Gerencia de Operaciones")
                        .estado("ACTIVO").role(adminRole).build());
                userRepository.save(User.builder()
                        .username("almacen.lead").email("m.rojas@nexuslogix.pe")
                        .password(passwordEncoder.encode("almacen123password"))
                        .nombre("Manuel").apellido("Rojas").area("Almacén Central Lurín")
                        .estado("ACTIVO").role(almacenRole).build());
                userRepository.save(User.builder()
                        .username("despacho.op").email("j.quispe@nexuslogix.pe")
                        .password(passwordEncoder.encode("despacho123password"))
                        .nombre("Jorge").apellido("Quispe").area("Distribución y Flota")
                        .estado("ACTIVO").role(despachoRole).build());
                userRepository.save(User.builder()
                        .username("cliente.minero").email("r.alarcon@mineradelsur.pe")
                        .password(passwordEncoder.encode("minero123password"))
                        .nombre("Roberto").apellido("Alarcón").area("Logística Mina Cuajone")
                        .estado("ACTIVO").role(clienteRole).build());
                log.info("Usuarios base inicializados.");
            }

            if (categoriaRepository.count() == 0) {
                Categoria c1 = categoriaRepository.save(new Categoria(null, "Seguridad Industrial (EPP)", "Equipos normados de protección personal", true));
                Categoria c2 = categoriaRepository.save(new Categoria(null, "Embalaje y Sellado de Carga", "Insumos pesados para pallets y bultos", true));
                Categoria c3 = categoriaRepository.save(new Categoria(null, "Herramientas de Carga y Maniobra", "Equipamiento hidráulico y manual", true));

                if (productoRepository.count() == 0) {
                    Producto p1 = productoRepository.save(new Producto(null, "EPP-001", "Casco de Seguridad Industrial 3M H-700", "Casco dieléctrico clase E con suspensión de 4 puntos", "UNIDAD", 45.50, 0, 20, "PASILLO-A-01", 0.42, true, c1));
                    Producto p2 = productoRepository.save(new Producto(null, "EPP-002", "Guantes de Nitrilo Industrial Alta Resistencia", "Guantes resistentes a aceites, hidrocarburos y abrasión", "PAR", 18.00, 0, 50, "PASILLO-A-02", 0.15, true, c1));
                    Producto p3 = productoRepository.save(new Producto(null, "EMB-101", "Cinta de Embalaje Transparente 2x100m (Pack x6)", "Cinta adhesiva acrílica para sellado hermético", "PACK", 36.00, 0, 15, "PASILLO-B-05", 1.80, true, c2));
                    Producto p4 = productoRepository.save(new Producto(null, "HER-201", "Transpaleta Manual Hidráulica 3 Toneladas", "Carretilla de carga con horquillas de acero reforzado", "UNIDAD", 1250.00, 0, 2, "ZONA-MAQUINARIA", 75.00, true, c3));

                    inventarioService.registrarMovimiento(p1.getId(), TipoMovimiento.INGRESO, 150, "OC-INIT-001", "Stock inicial automático", 1L);
                    inventarioService.registrarMovimiento(p2.getId(), TipoMovimiento.INGRESO, 320, "OC-INIT-001", "Stock inicial automático", 1L);
                    inventarioService.registrarMovimiento(p3.getId(), TipoMovimiento.INGRESO, 85, "OC-INIT-002", "Stock inicial automático", 1L);
                    inventarioService.registrarMovimiento(p4.getId(), TipoMovimiento.INGRESO, 8, "OC-INIT-003", "Stock inicial automático", 1L);
                }
            }

            if (clienteRepository.count() == 0) {
                Cliente cl1 = new Cliente();
                cl1.setRuc("20512345678");
                cl1.setRazonSocial("Consorcio Minero del Sur S.A.A.");
                cl1.setDireccionFiscal("Av. Manuel Olguín 335, Of. 1201, Surco, Lima");
                cl1.setTelefono("01-7104500");
                cl1.setContactoNombre("Ing. Roberto Alarcón");
                cl1.setEmail("compras@mineradelsur.pe");
                cl1.setSectorIndustrial("Minería a Tajo Abierto (Cuajone)");
                cl1.setEstado("ACTIVO");
                clienteRepository.save(cl1);

                Cliente cl2 = new Cliente();
                cl2.setRuc("20458963211");
                cl2.setRazonSocial("Constructora e Inmobiliaria Los Andes S.A.C.");
                cl2.setDireccionFiscal("Av. República de Panamá 3540, San Isidro, Lima");
                cl2.setTelefono("01-4458962");
                cl2.setContactoNombre("Ing. Roberto Silva");
                cl2.setEmail("compras@losandes.pe");
                cl2.setSectorIndustrial("Construcción e Infraestructura Vial");
                cl2.setEstado("ACTIVO");
                clienteRepository.save(cl2);
            }
        };
    }
}

package com.pcfactory.ecommerce.controller;

import com.pcfactory.ecommerce.dto.webpay.WebpayCreateResponse;
import com.pcfactory.ecommerce.model.Transaccion;
import com.pcfactory.ecommerce.service.WebpayService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/webpay")
public class WebpayController {

    private final WebpayService webpayService;

    public WebpayController(WebpayService webpayService) {
        this.webpayService = webpayService;
    }

    // 1. Crea una transacción y obtiene token + URL desde Webpay
    @GetMapping("/crear")
    public ResponseEntity<WebpayCreateResponse> crearTransaccion(
            @RequestParam BigDecimal monto,
            @RequestParam String urlRetorno) {

        return ResponseEntity.ok(
                webpayService.iniciarPago(monto, urlRetorno)
        );
    }

    // 2. Webpay vuelve mediante POST con token_ws
    @RequestMapping(
            value = "/confirmar",
            method = {RequestMethod.POST, RequestMethod.GET}
    )
    public ResponseEntity<Transaccion> confirmarTransaccion(
            @RequestParam(name = "token_ws", required = false) String tokenWs,
            @RequestParam(name = "TBK_TOKEN", required = false) String tbkToken,
            @RequestParam(name = "TBK_ORDEN_COMPRA", required = false) String buyOrder,
            @RequestParam(name = "TBK_ID_SESION", required = false) String sessionId) {

        // Pago normal: Webpay entrega token_ws
        if (tokenWs != null && !tokenWs.isBlank()) {
            return ResponseEntity.ok(
                    webpayService.finalizarPago(tokenWs)
            );
        }

        // Pago cancelado o interrumpido
        return ResponseEntity.ok(
                webpayService.registrarPagoInterrumpido(
                        tbkToken,
                        buyOrder,
                        sessionId
                )
        );
    }

    // 3. Permite mostrar las transacciones guardadas
    @GetMapping("/transacciones")
    public ResponseEntity<List<Transaccion>> listarTransacciones() {
        return ResponseEntity.ok(
                webpayService.listarTransacciones()
        );
    }
}
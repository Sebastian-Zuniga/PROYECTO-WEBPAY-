package com.pcfactory.ecommerce.service;

import com.pcfactory.ecommerce.config.WebpayProperties;
import com.pcfactory.ecommerce.dto.webpay.WebpayCommitResponse;
import com.pcfactory.ecommerce.dto.webpay.WebpayCreateRequest;
import com.pcfactory.ecommerce.dto.webpay.WebpayCreateResponse;
import com.pcfactory.ecommerce.model.Transaccion;
import com.pcfactory.ecommerce.repository.TransaccionRepository;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.List;

import static org.springframework.http.HttpStatus.BAD_GATEWAY;
import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@Service
public class WebpayService {

    private static final String TRANSACTIONS_PATH = "/rswebpaytransaction/api/webpay/v1.2/transactions";

    private final TransaccionRepository transaccionRepository;
    private final WebClient webpayClient;

    public WebpayService(TransaccionRepository transaccionRepository,
                         WebpayProperties properties,
                         WebClient.Builder webClientBuilder) {
        this.transaccionRepository = transaccionRepository;
        validarConfiguracion(properties);
        this.webpayClient = webClientBuilder
                .baseUrl(properties.getBaseUrl())
                .defaultHeader("Tbk-Api-Key-Id", properties.getCommerceCode())
                .defaultHeader("Tbk-Api-Key-Secret", properties.getApiKey())
                .defaultHeader("Accept", MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    public WebpayCreateResponse iniciarPago(BigDecimal monto, String urlRetorno) {
        validarDatosCreacion(monto, urlRetorno);

        String buyOrder = "ORD-" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
        String sessionId = "SESS-" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);

        Transaccion transaccion = new Transaccion();
        transaccion.setBuyOrder(buyOrder);
        transaccion.setSessionId(sessionId);
        transaccion.setAmount(monto);
        transaccion.setEstado(Transaccion.ESTADO_CREADO);
        transaccion.setFechaCreacion(LocalDateTime.now());
        transaccion.setFechaActualizacion(LocalDateTime.now());
        transaccionRepository.save(transaccion);

        WebpayCreateRequest request = new WebpayCreateRequest(buyOrder, sessionId, monto, urlRetorno);

        try {
            WebpayCreateResponse respuesta = webpayClient.post()
                    .uri(TRANSACTIONS_PATH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(request)
                    .retrieve()
                    .onStatus(status -> status.isError(), response ->
                            response.bodyToMono(String.class)
                                    .defaultIfEmpty("Sin detalle")
                                    .map(body -> new ResponseStatusException(
                                            BAD_GATEWAY,
                                            "Webpay rechazó la creación de la transacción: " + body)))
                    .bodyToMono(WebpayCreateResponse.class)
                    .block();

            if (respuesta == null || esVacio(respuesta.token()) || esVacio(respuesta.url())) {
                throw new ResponseStatusException(BAD_GATEWAY, "Webpay no retornó token y URL válidos");
            }

            transaccion.setTokenWebpay(respuesta.token());
            transaccion.setFechaActualizacion(LocalDateTime.now());
            transaccionRepository.save(transaccion);
            return respuesta;
        } catch (ResponseStatusException exception) {
            marcarNoPagado(transaccion, null, null, null);
            throw exception;
        } catch (Exception exception) {
            marcarNoPagado(transaccion, null, null, null);
            throw new ResponseStatusException(BAD_GATEWAY, "No fue posible comunicarse con Webpay", exception);
        }
    }

    public List<Transaccion> listarTransacciones() {
        return transaccionRepository.findAll();
    }

    public Transaccion finalizarPago(String token) {
        if (esVacio(token)) {
            throw new ResponseStatusException(BAD_REQUEST, "El token de Webpay es obligatorio");
        }

        Transaccion transaccion = transaccionRepository.findByTokenWebpay(token)
                .orElseThrow(() -> new ResponseStatusException(
                        NOT_FOUND,
                        "No existe una transacción para el token recibido"));

        try {
            WebpayCommitResponse respuesta = webpayClient.put()
                    .uri(TRANSACTIONS_PATH + "/{token}", token)
                    .contentType(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .onStatus(status -> status.isError(), response ->
                            response.bodyToMono(String.class)
                                    .defaultIfEmpty("Sin detalle")
                                    .map(body -> new ResponseStatusException(
                                            BAD_GATEWAY,
                                            "Webpay rechazó la confirmación: " + body)))
                    .bodyToMono(WebpayCommitResponse.class)
                    .block();

            if (respuesta == null) {
                throw new ResponseStatusException(BAD_GATEWAY, "Webpay no retornó información de confirmación");
            }

            boolean datosCoinciden = transaccion.getBuyOrder().equals(respuesta.buyOrder())
                    && transaccion.getSessionId().equals(respuesta.sessionId())
                    && transaccion.getAmount().compareTo(respuesta.amount()) == 0;

            boolean pagoAutorizado = datosCoinciden
                    && Integer.valueOf(0).equals(respuesta.responseCode())
                    && "AUTHORIZED".equalsIgnoreCase(respuesta.status());

            transaccion.setEstado(pagoAutorizado
                    ? Transaccion.ESTADO_PAGADO
                    : Transaccion.ESTADO_NO_PAGADO);
            transaccion.setStatusWebpay(respuesta.status());
            transaccion.setResponseCode(respuesta.responseCode());
            transaccion.setAuthorizationCode(respuesta.authorizationCode());
            transaccion.setFechaActualizacion(LocalDateTime.now());
            return transaccionRepository.save(transaccion);
        } catch (ResponseStatusException exception) {
            marcarNoPagado(transaccion, null, null, null);
            throw exception;
        } catch (Exception exception) {
            marcarNoPagado(transaccion, null, null, null);
            throw new ResponseStatusException(BAD_GATEWAY, "No fue posible confirmar el pago con Webpay", exception);
        }
    }

    public Transaccion registrarPagoInterrumpido(String tbkToken, String buyOrder, String sessionId) {
        Transaccion transaccion = buscarTransaccionInterrumpida(tbkToken, buyOrder, sessionId);
        return marcarNoPagado(transaccion, "ABORTED", null, null);
    }

    private Transaccion buscarTransaccionInterrumpida(String tbkToken, String buyOrder, String sessionId) {
        if (!esVacio(tbkToken)) {
            return transaccionRepository.findByTokenWebpay(tbkToken)
                    .orElseThrow(() -> new ResponseStatusException(
                            NOT_FOUND,
                            "No existe una transacción para el token interrumpido"));
        }

        if (!esVacio(buyOrder)) {
            return transaccionRepository.findByBuyOrder(buyOrder)
                    .orElseThrow(() -> new ResponseStatusException(
                            NOT_FOUND,
                            "No existe una transacción para la orden recibida"));
        }

        if (!esVacio(sessionId)) {
            return transaccionRepository.findBySessionId(sessionId)
                    .orElseThrow(() -> new ResponseStatusException(
                            NOT_FOUND,
                            "No existe una transacción para la sesión recibida"));
        }

        throw new ResponseStatusException(
                BAD_REQUEST,
                "Webpay no entregó token_ws ni datos de una transacción interrumpida");
    }

    private Transaccion marcarNoPagado(Transaccion transaccion,
                                        String statusWebpay,
                                        Integer responseCode,
                                        String authorizationCode) {
        transaccion.setEstado(Transaccion.ESTADO_NO_PAGADO);
        if (statusWebpay != null) {
            transaccion.setStatusWebpay(statusWebpay);
        }
        if (responseCode != null) {
            transaccion.setResponseCode(responseCode);
        }
        if (authorizationCode != null) {
            transaccion.setAuthorizationCode(authorizationCode);
        }
        transaccion.setFechaActualizacion(LocalDateTime.now());
        return transaccionRepository.save(transaccion);
    }

    private void validarConfiguracion(WebpayProperties properties) {
        if (esVacio(properties.getBaseUrl())
                || esVacio(properties.getCommerceCode())
                || esVacio(properties.getApiKey())) {
            throw new IllegalStateException(
                    "Falta configurar webpay.base-url, webpay.commerce-code o webpay.api-key");
        }
    }

    private void validarDatosCreacion(BigDecimal monto, String urlRetorno) {
        if (monto == null || monto.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ResponseStatusException(BAD_REQUEST, "El monto debe ser mayor que cero");
        }
        if (esVacio(urlRetorno)) {
            throw new ResponseStatusException(BAD_REQUEST, "La URL de retorno es obligatoria");
        }
        try {
            URI uri = URI.create(urlRetorno);
            if (!("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(BAD_REQUEST, "La URL de retorno no es válida");
        }
    }

    private boolean esVacio(String valor) {
        return valor == null || valor.isBlank();
    }
}

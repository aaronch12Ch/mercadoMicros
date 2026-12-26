package com.app.orderservice.controller;

import com.app.orderservice.dto.CourierViews;
import com.app.orderservice.service.CourierService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal")
@PreAuthorize("hasRole('SERVICE')")
public class InternalCourierController {

    private final CourierService couriers;

    InternalCourierController(CourierService couriers) {
        this.couriers = couriers;
    }

    @PostMapping("/orders/available")
    List<CourierViews.Available> available(@Valid @RequestBody CourierViews.Search search) {
        return couriers.available(search.marketIds());
    }

    @GetMapping("/couriers/{courierId}/order")
    CourierViews.Delivery current(@PathVariable long courierId) {
        return couriers.current(courierId);
    }

    @PostMapping("/orders/{orderId}/take")
    CourierViews.Delivery take(@PathVariable long orderId, @Valid @RequestBody CourierViews.Take request) {
        return couriers.take(orderId, request.courierId(), request.marketIds());
    }

    @PostMapping("/orders/{orderId}/release")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void release(@PathVariable long orderId, @Valid @RequestBody CourierViews.Courier request) {
        couriers.release(orderId, request.courierId());
    }

    @PostMapping("/orders/{orderId}/pickup")
    CourierViews.Delivery pickUp(@PathVariable long orderId, @Valid @RequestBody CourierViews.Courier request) {
        return couriers.pickUp(orderId, request.courierId());
    }

    @PostMapping("/orders/{orderId}/complete")
    CourierViews.Delivery complete(@PathVariable long orderId, @Valid @RequestBody CourierViews.Code request) {
        return couriers.complete(orderId, request.courierId(), request.code());
    }

    @GetMapping("/orders/{orderId}/tracking")
    CourierViews.Tracking tracking(@PathVariable long orderId) {
        return couriers.tracking(orderId);
    }
}

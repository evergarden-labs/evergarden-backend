package com.evergarden.evergardenbackend.garden.controller;

import com.evergarden.evergardenbackend.garden.dto.Garden;
import com.evergarden.evergardenbackend.garden.dto.GardenObjectResponse;
import com.evergarden.evergardenbackend.garden.service.GardenService;
import com.evergarden.evergardenbackend.global.response.ApiResponse;
import com.evergarden.evergardenbackend.global.security.AuthPrincipal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** GARDEN-01(정원·도감). 명세: {@code evergardenapi.yaml}의 {@code /garden}·{@code /garden-objects}. */
@RestController
@RequiredArgsConstructor
public class GardenController {

    private final GardenService gardenService;

    @GetMapping("/garden")
    public ApiResponse<Garden> getMyGarden(@AuthenticationPrincipal AuthPrincipal me) {
        return ApiResponse.of(gardenService.getMyGarden(me.userId()));
    }

    @GetMapping("/garden-objects")
    public ApiResponse<List<GardenObjectResponse>> listGardenObjects() {
        return ApiResponse.of(gardenService.listGardenObjects());
    }
}

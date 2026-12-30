package io.github.gbolahan507.giveaway.item;

import io.github.gbolahan507.giveaway.common.InvalidCredentialsException;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.Optional;
import java.util.UUID;

@RestController
@RequestMapping("/items")
public class ItemController {

    private final ItemService itemService;


    private static UUID userIdOf(Jwt jwt) {
        if (jwt == null) {
            return null;                        // anonymous — GET /items/{id} allows it
        }
        String subject = jwt.getSubject();
        if (subject == null) {
            throw new InvalidCredentialsException();   // signed by us, but not one of ours
        }
        return UUID.fromString(subject);
    }

    public ItemController(ItemService itemService){

        this.itemService = itemService;

    }

    @PostMapping
    public ResponseEntity<ItemDetail> post(@AuthenticationPrincipal Jwt jwt,
             @Valid @RequestBody CreateItemRequest request ) {

        ItemDetail created = itemService.post(request, userIdOf(jwt));
        return ResponseEntity.created(URI.create("/items/" + created.id())).body(created);
    }


    @GetMapping("/{id}")
    public ItemDetail get( @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id) {
        return  itemService.detail(id, userIdOf(jwt));

    }

    @GetMapping
    public  Page<ItemSummary> browse(@RequestParam(required = false) String area,
                                     @RequestParam(required = false) Category category,
                                     @RequestParam(required = false) ItemStatus status,
                                     @PageableDefault(size = 20) Pageable pageable) {
        return  itemService.browse(area, category,status,pageable);


    }




    @PostMapping("/{id}/claim")
    public ItemDetail claim(@AuthenticationPrincipal Jwt jwt,
             @PathVariable UUID id) {
        return  itemService.claim(id, userIdOf(jwt));
    }




}

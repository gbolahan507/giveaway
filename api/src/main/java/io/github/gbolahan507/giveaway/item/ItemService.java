package io.github.gbolahan507.giveaway.item;

import io.github.gbolahan507.giveaway.auth.User;
import io.github.gbolahan507.giveaway.auth.UserRepository;
import io.github.gbolahan507.giveaway.common.CannotClaimOwnItemException;
import io.github.gbolahan507.giveaway.common.ItemAlreadyClaimedException;
import io.github.gbolahan507.giveaway.common.ItemNotFoundException;
import io.github.gbolahan507.giveaway.common.UserNotFoundException;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.Pageable;

import java.time.Clock;

import java.util.List;
import java.util.UUID;

@Service
public class ItemService {

    private final ItemRepository itemRepository;
    private final UserRepository userRepository;
    private final Clock clock;

    public  ItemService ( ItemRepository itemRepository, UserRepository userRepository, Clock clock ) {
        this.itemRepository = itemRepository;
        this.userRepository = userRepository;
        this.clock = clock;
    }





    @Transactional
    public ItemDetail claim(UUID itemId, UUID userId) {

        Item existing = itemRepository.findItemWithPosterAndClaimer(itemId)
                .orElseThrow(() -> new ItemNotFoundException(itemId));          // 404

        if (existing.getPostedBy().getId().equals(userId)) {
            throw new CannotClaimOwnItemException(itemId);                      // 403
        }

        if (existing.getClaimedBy() != null
                && existing.getClaimedBy().getId().equals(userId)) {
            return ItemDetail.from(existing, userId);                           // 200, idempotent
        }

        User claimer = userRepository.getReferenceById(userId);

        int updated = itemRepository.claim(itemId, claimer, clock.instant());

        // both findById() and getReferenceById() retrieve an entity by its ID, but they behave differently.
        // findById : This actually queries the database immediately.
        // getReferenceById : This usually gives you a lazy reference/proxy instead of immediately loading the entire entity.


        if (updated == 0) {
                Item current = itemRepository.findItemWithPosterAndClaimer(itemId)
                        .orElseThrow(() -> new ItemNotFoundException(itemId));

                if(current.getClaimedBy() != null && current.getClaimedBy().getId().equals(userId)){
                    return ItemDetail.from(current, userId);
                }

            throw new ItemAlreadyClaimedException(itemId);                      // 409
        }


        return ItemDetail.from(
                itemRepository.findItemWithPosterAndClaimer(itemId).orElseThrow(), userId);
    }


    @Transactional
    public ItemDetail post(CreateItemRequest request, UUID userId) {
        User poster = userRepository.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));

        Item item = new Item(
                request.title(),
                request.description(),
                request.category(),
                request.area(),
                request.contact(),
                poster
        );

        return ItemDetail.from(itemRepository.save(item), userId);
    }


    @Transactional(readOnly = true)
    public ItemDetail detail(UUID itemId, UUID viewerId) {
        Item item = itemRepository.findItemWithPosterAndClaimer(itemId)
                .orElseThrow(() -> new ItemNotFoundException(itemId));

        return ItemDetail.from(item, viewerId);
    }


    @Transactional(readOnly = true)
    public Page<ItemSummary> browse(String area, Category category, ItemStatus status, Pageable pageable) {
        return  itemRepository.findSummaries(area, category,status, pageable);
    }





}

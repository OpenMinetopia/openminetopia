package nl.openminetopia.modules.backpack.session;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import nl.openminetopia.modules.backpack.menus.BackpackMenu;

import java.util.UUID;

@Getter
@RequiredArgsConstructor
public class BackpackSession {

    private final UUID viewer;
    private final UUID owner;
    private final UUID backpackId;
    private final String title;
    private final int rows;
    private BackpackMenu menu;

    public void attachMenu(BackpackMenu menu) {
        this.menu = menu;
    }
}
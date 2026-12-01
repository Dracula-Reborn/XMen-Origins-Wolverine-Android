// wolverine - ReXGlue Recompiled Project

#include <rex/app/title_app.h>

#include "generated/default/wolverine_init.h"

class WolverineApp : public rex::app::TitleApp {
 public:
  WolverineApp() : TitleApp("wolverine", kPPCImageConfig) {}
};

REX_TITLE_APP(WolverineApp)
